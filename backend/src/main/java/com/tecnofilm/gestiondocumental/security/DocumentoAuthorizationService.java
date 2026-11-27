package com.tecnofilm.gestiondocumental.security;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoPermiso;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.exception.AccessDeniedBusinessException;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Política centralizada de autorización documental.
 * Evalúa rol, departamento, nivel de confidencialidad, estado del documento,
 * permisos granulares en documento_permisos y vigencia temporal.
 */
@Service
@RequiredArgsConstructor
public class DocumentoAuthorizationService {

    public static final String ROL_ADMIN_TI = "ADMIN_TI";
    public static final String ROL_RESPONSABLE_AREA = "RESPONSABLE_AREA";
    public static final String ROL_EMPLEADO = "EMPLEADO";

    private final DocumentoPermisoRepository documentoPermisoRepository;
    private final AuditService auditService;

    /**
     * Genera el predicado JPA Criteria para restringir listados y búsquedas
     * únicamente a los documentos visibles para el usuario autenticado.
     */
    public Specification<Documento> especificacionVisiblePara(Usuario usuario) {
        Set<String> roles = extraerRoles(usuario);
        boolean esAdminTi = roles.contains(ROL_ADMIN_TI);
        boolean esResponsable = roles.contains(ROL_RESPONSABLE_AREA);
        Long usuarioId = usuario.getId();
        Long departamentoId = usuario.getDepartamento().getId();
        LocalDateTime ahora = LocalDateTime.now();

        return (root, query, cb) -> {
            Subquery<Long> permisoSubquery = query.subquery(Long.class);
            Root<DocumentoPermiso> permisoRoot = permisoSubquery.from(DocumentoPermiso.class);
            permisoSubquery.select(permisoRoot.get("id"));
            permisoSubquery.where(
                    cb.equal(permisoRoot.get("documento"), root),
                    cb.isTrue(permisoRoot.get("activo")),
                    cb.isTrue(permisoRoot.get("puedeVer")),
                    cb.or(
                            cb.isNull(permisoRoot.get("expiraEn")),
                            cb.greaterThan(permisoRoot.get("expiraEn"), ahora)
                    ),
                    cb.or(
                            cb.equal(permisoRoot.get("usuario").get("id"), usuarioId),
                            cb.equal(permisoRoot.get("departamento").get("id"), departamentoId)
                    )
            );
            Predicate tienePermisoVer = cb.exists(permisoSubquery);

            Predicate publico = cb.equal(root.get("nivelConfidencialidad"), NivelConfidencialidad.PUBLICO_INTERNO);

            Predicate departamentalBase = cb.equal(root.get("departamento").get("id"), departamentoId);
            Predicate departamental = cb.and(
                    cb.equal(root.get("nivelConfidencialidad"), NivelConfidencialidad.DEPARTAMENTAL),
                    esAdminTi ? cb.conjunction() : cb.or(departamentalBase, tienePermisoVer)
            );

            Predicate confidencial = cb.and(
                    cb.equal(root.get("nivelConfidencialidad"), NivelConfidencialidad.CONFIDENCIAL),
                    esResponsable
                            ? cb.or(cb.equal(root.get("departamento").get("id"), departamentoId), tienePermisoVer)
                            : tienePermisoVer
            );

            Predicate restringido = cb.and(
                    cb.equal(root.get("nivelConfidencialidad"), NivelConfidencialidad.RESTRINGIDO),
                    tienePermisoVer
            );

            return cb.or(publico, departamental, confidencial, restringido);
        };
    }

    public void verificarPuedeVer(Documento doc, Usuario user) {
        if (!tieneAccesoLectura(doc, user)) {
            registrarDenegacion(user, doc, "VER_DOCUMENTO");
            throw new AccessDeniedBusinessException("No tiene autorización para consultar este documento");
        }
    }

    public boolean puedeVerSilencioso(Documento doc, Usuario user) {
        return tieneAccesoLectura(doc, user);
    }

    public void verificarPuedeDescargar(Documento doc, Usuario user) {
        if (!tieneAccesoDescarga(doc, user)) {
            registrarDenegacion(user, doc, "DESCARGAR_DOCUMENTO");
            throw new AccessDeniedBusinessException("No tiene autorización para descargar este documento");
        }
    }

    public void verificarPuedeCrear(Long departamentoId, Usuario user) {
        Set<String> roles = extraerRoles(user);
        boolean mismoDepartamento = user.getDepartamento().getId().equals(departamentoId);

        if (roles.contains(ROL_ADMIN_TI)) {
            return;
        }
        if (roles.contains(ROL_RESPONSABLE_AREA) && mismoDepartamento) {
            return;
        }
        if (roles.contains(ROL_EMPLEADO)
                && mismoDepartamento
                && Boolean.TRUE.equals(user.getPuedeSubirDocumentos())) {
            return;
        }

        registrarDenegacion(user, null, "CREAR_DOCUMENTO_DEPTO_" + departamentoId);
        throw new AccessDeniedBusinessException(
                "No tiene autorización para registrar documentos en el departamento seleccionado");
    }

    public void verificarPuedeSubirOAnalizar(Usuario user) {
        Set<String> roles = extraerRoles(user);
        if (roles.contains(ROL_ADMIN_TI)
                || roles.contains(ROL_RESPONSABLE_AREA)
                || (roles.contains(ROL_EMPLEADO) && Boolean.TRUE.equals(user.getPuedeSubirDocumentos()))) {
            return;
        }
        registrarDenegacion(user, null, "ANALIZAR_DOCUMENTO");
        throw new AccessDeniedBusinessException(
                "No tiene autorización para analizar o registrar documentos");
    }

    public void verificarPuedeEditar(Documento doc, Usuario user) {
        if (!tieneAccesoEdicion(doc, user)) {
            registrarDenegacion(user, doc, "EDITAR_DOCUMENTO");
            throw new AccessDeniedBusinessException("No tiene autorización para modificar este documento");
        }
    }

    public void verificarPuedeArchivarOEliminar(Documento doc, Usuario user, String operacion) {
        Set<String> roles = extraerRoles(user);
        boolean mismoDepartamento = doc.getDepartamento().getId().equals(user.getDepartamento().getId());
        NivelConfidencialidad nivel = doc.getNivelConfidencialidad();
        List<DocumentoPermiso> permisos = permisosVigentes(doc, user);
        boolean permisoEdicion = permisos.stream().anyMatch(p -> Boolean.TRUE.equals(p.getPuedeEditar()));

        boolean permitido = false;
        if (roles.contains(ROL_RESPONSABLE_AREA) && mismoDepartamento
                && (nivel != NivelConfidencialidad.RESTRINGIDO || permisoEdicion)) {
            permitido = true;
        } else if (roles.contains(ROL_ADMIN_TI)
                && ((nivel == NivelConfidencialidad.PUBLICO_INTERNO || nivel == NivelConfidencialidad.DEPARTAMENTAL)
                || permisoEdicion)) {
            permitido = true;
        }

        if (!permitido) {
            registrarDenegacion(user, doc, operacion);
            throw new AccessDeniedBusinessException("No tiene autorización para " + operacion.toLowerCase() + " este documento");
        }
    }

    public void verificarPuedeGestionarPermisos(Documento doc, Usuario user) {
        Set<String> roles = extraerRoles(user);
        boolean mismoDepartamento = doc.getDepartamento().getId().equals(user.getDepartamento().getId());
        NivelConfidencialidad nivel = doc.getNivelConfidencialidad();
        boolean permisoEdicion = permisosVigentes(doc, user).stream()
                .anyMatch(p -> Boolean.TRUE.equals(p.getPuedeEditar()));

        boolean permitido = false;
        if (roles.contains(ROL_RESPONSABLE_AREA) && mismoDepartamento
                && (nivel != NivelConfidencialidad.RESTRINGIDO || permisoEdicion)) {
            permitido = true;
        } else if (roles.contains(ROL_ADMIN_TI)
                && ((nivel == NivelConfidencialidad.PUBLICO_INTERNO || nivel == NivelConfidencialidad.DEPARTAMENTAL)
                || permisoEdicion)) {
            permitido = true;
        }

        if (!permitido) {
            registrarDenegacion(user, doc, "GESTIONAR_PERMISOS");
            throw new AccessDeniedBusinessException("No tiene autorización para administrar permisos de este documento");
        }
    }

    public void verificarPuedeGestionarPermisosEnRegistro(Usuario user) {
        Set<String> roles = extraerRoles(user);
        if (roles.contains(ROL_ADMIN_TI) || roles.contains(ROL_RESPONSABLE_AREA)) {
            return;
        }
        registrarDenegacion(user, null, "GESTIONAR_PERMISOS_REGISTRO");
        throw new AccessDeniedBusinessException("No tiene autorización para asignar permisos documentales");
    }

    private boolean tieneAccesoLectura(Documento doc, Usuario user) {
        Set<String> roles = extraerRoles(user);
        boolean mismoDepartamento = doc.getDepartamento().getId().equals(user.getDepartamento().getId());
        NivelConfidencialidad nivel = doc.getNivelConfidencialidad();

        if (nivel == NivelConfidencialidad.PUBLICO_INTERNO) {
            return true;
        }
        if (nivel == NivelConfidencialidad.DEPARTAMENTAL) {
            if (roles.contains(ROL_ADMIN_TI) || mismoDepartamento) {
                return true;
            }
            return permisosVigentes(doc, user).stream().anyMatch(p -> Boolean.TRUE.equals(p.getPuedeVer()));
        }
        if (nivel == NivelConfidencialidad.CONFIDENCIAL) {
            if (roles.contains(ROL_RESPONSABLE_AREA) && mismoDepartamento) {
                return true;
            }
            return permisosVigentes(doc, user).stream().anyMatch(p -> Boolean.TRUE.equals(p.getPuedeVer()));
        }
        // RESTRINGIDO: únicamente con permiso explícito vigente (ni ADMIN_TI tiene acceso automático)
        return permisosVigentes(doc, user).stream().anyMatch(p -> Boolean.TRUE.equals(p.getPuedeVer()));
    }

    private boolean tieneAccesoDescarga(Documento doc, Usuario user) {
        Set<String> roles = extraerRoles(user);
        boolean mismoDepartamento = doc.getDepartamento().getId().equals(user.getDepartamento().getId());
        NivelConfidencialidad nivel = doc.getNivelConfidencialidad();

        if (nivel == NivelConfidencialidad.PUBLICO_INTERNO) {
            return true;
        }
        if (nivel == NivelConfidencialidad.DEPARTAMENTAL && (roles.contains(ROL_ADMIN_TI) || mismoDepartamento)) {
            return true;
        }
        if (nivel == NivelConfidencialidad.CONFIDENCIAL && roles.contains(ROL_RESPONSABLE_AREA) && mismoDepartamento) {
            return true;
        }
        return permisosVigentes(doc, user).stream().anyMatch(p -> Boolean.TRUE.equals(p.getPuedeDescargar()));
    }

    private boolean tieneAccesoEdicion(Documento doc, Usuario user) {
        Set<String> roles = extraerRoles(user);
        boolean mismoDepartamento = doc.getDepartamento().getId().equals(user.getDepartamento().getId());
        NivelConfidencialidad nivel = doc.getNivelConfidencialidad();

        if (permisosVigentes(doc, user).stream().anyMatch(p -> Boolean.TRUE.equals(p.getPuedeEditar()))) {
            return true;
        }
        if (roles.contains(ROL_RESPONSABLE_AREA) && mismoDepartamento && nivel != NivelConfidencialidad.RESTRINGIDO) {
            return true;
        }
        return roles.contains(ROL_ADMIN_TI)
                && (nivel == NivelConfidencialidad.PUBLICO_INTERNO || nivel == NivelConfidencialidad.DEPARTAMENTAL);
    }

    private List<DocumentoPermiso> permisosVigentes(Documento doc, Usuario user) {
        return documentoPermisoRepository.findVigentesParaUsuario(
                doc.getId(),
                user.getId(),
                user.getDepartamento().getId(),
                LocalDateTime.now()
        );
    }

    private Set<String> extraerRoles(Usuario user) {
        return user.getRoles().stream()
                .map(Rol::getNombre)
                .collect(Collectors.toSet());
    }

    private void registrarDenegacion(Usuario user, Documento doc, String operacion) {
        auditService.registrarEventoSeguridad(
                user.getId(),
                user.getUsername(),
                doc != null ? doc.getId() : null,
                AuditAction.ACCESO_DENEGADO,
                "DOCUMENTO",
                doc != null ? doc.getId() : null,
                Map.of(
                        "operacion", operacion,
                        "nivelConfidencialidad", doc != null ? doc.getNivelConfidencialidad().name() : "N/A"
                )
        );
    }
}
