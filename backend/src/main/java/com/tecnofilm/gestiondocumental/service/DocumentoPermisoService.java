package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoPermisoRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoPermisoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.UsuarioDestinatarioResponse;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoPermiso;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class DocumentoPermisoService {

    private final DocumentoPermisoRepository permisoRepository;
    private final DocumentoRepository documentoRepository;
    private final UsuarioRepository usuarioRepository;
    private final DepartamentoRepository departamentoRepository;
    private final DocumentoAuthorizationService authorizationService;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<DocumentoPermisoResponse> listarPorDocumento(Long documentoId) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeGestionarPermisos(documento, actual);

        return permisoRepository.findAllByDocumentoIdAndActivoTrueOrderByCreadoEnDesc(documentoId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UsuarioDestinatarioResponse> listarDestinatariosUsuarios(Long documentoId) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeGestionarPermisos(documento, actual);

        Long creadorProtegidoId = creadorTieneAccesoProtegido(documento)
                ? documento.getRegistradoPor().getId()
                : null;
        return obtenerDestinatariosUsuariosActivos(actual.getId(), creadorProtegidoId);
    }

    @Transactional(readOnly = true)
    public List<UsuarioDestinatarioResponse> listarDestinatariosUsuariosParaRegistro() {
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeGestionarPermisosEnRegistro(actual);
        return obtenerDestinatariosUsuariosActivos(actual.getId(), null);
    }

    @Transactional
    public DocumentoPermisoResponse otorgar(Long documentoId, DocumentoPermisoRequest request) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeGestionarPermisos(documento, actual);

        return guardarPermisoUpsert(documento, actual, request);
    }

    @Transactional
    public void otorgarPermisosIniciales(
            Documento documento,
            Usuario actual,
            List<DocumentoPermisoRequest> requests
    ) {
        if (requests == null || requests.isEmpty()) {
            return;
        }
        authorizationService.verificarPuedeGestionarPermisosEnRegistro(actual);
        authorizationService.verificarPuedeGestionarPermisos(documento, actual);
        for (DocumentoPermisoRequest req : requests) {
            guardarPermisoUpsert(documento, actual, req);
        }
    }

    @Transactional
    public DocumentoPermisoResponse actualizar(Long documentoId, Long permisoId, DocumentoPermisoRequest request) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeGestionarPermisos(documento, actual);

        DocumentoPermiso permiso = permisoRepository.findByIdAndDocumentoId(permisoId, documentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Permiso documental no encontrado"));
        validarPermisoNoEsPropioNiCreador(documento, actual, permiso, "modificar");

        Capacidades caps = validarYNormalizarCapacidades(request);
        Destinatario destino = resolverDestinatario(request);
        validarDestinatarioPermitido(documento, actual, destino);
        Optional<DocumentoPermiso> existente = buscarPermisoPorDestinatario(documentoId, destino);

        DocumentoPermiso target;
        if (existente.isPresent() && !existente.get().getId().equals(permiso.getId())) {
            DocumentoPermiso conflicto = existente.get();
            if (Boolean.TRUE.equals(conflicto.getActivo())) {
                throw new BusinessRuleException("Ya existe un permiso activo para el destinatario seleccionado");
            }
            // Desactivar el registro anterior antes de reactivar la fila del destinatario destino
            // para respetar uq_permiso_doc_usuario / uq_permiso_doc_depto.
            permiso.setActivo(Boolean.FALSE);
            permisoRepository.saveAndFlush(permiso);
            target = conflicto;
        } else {
            permiso.setUsuario(destino.usuario());
            permiso.setDepartamento(destino.departamento());
            target = permiso;
        }

        aplicarCamposYGuardar(target, documento, actual, caps, request, "ACTUALIZACION");
        return toResponse(target);
    }

    @Transactional
    public void revocar(Long documentoId, Long permisoId) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeGestionarPermisos(documento, actual);

        DocumentoPermiso permiso = permisoRepository.findByIdAndDocumentoId(permisoId, documentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Permiso documental no encontrado"));
        validarPermisoNoEsPropioNiCreador(documento, actual, permiso, "revocar");

        permiso.setActivo(Boolean.FALSE);
        permisoRepository.save(permiso);

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.PERMISO_REVOCADO,
                "DOCUMENTO_PERMISO",
                permiso.getId(),
                Map.of("documentoCodigo", documento.getCodigo())
        );
    }

    private List<UsuarioDestinatarioResponse> obtenerDestinatariosUsuariosActivos(
            Long usuarioActualId,
            Long creadorProtegidoId
    ) {
        return usuarioRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByUsernameAsc().stream()
                .filter(u -> !Objects.equals(u.getId(), usuarioActualId))
                .filter(u -> creadorProtegidoId == null || !Objects.equals(u.getId(), creadorProtegidoId))
                .map(u -> new UsuarioDestinatarioResponse(
                        u.getId(),
                        u.getUsername(),
                        (u.getNombres() + " " + u.getApellidos()).trim(),
                        u.getDepartamento().getNombre()
                ))
                .toList();
    }

    private DocumentoPermisoResponse guardarPermisoUpsert(
            Documento documento,
            Usuario actual,
            DocumentoPermisoRequest request
    ) {
        Capacidades caps = validarYNormalizarCapacidades(request);
        Destinatario destino = resolverDestinatario(request);
        validarDestinatarioPermitido(documento, actual, destino);

        DocumentoPermiso permiso = buscarPermisoPorDestinatario(documento.getId(), destino)
                .orElseGet(() -> DocumentoPermiso.builder()
                        .documento(documento)
                        .usuario(destino.usuario())
                        .departamento(destino.departamento())
                        .build());

        DocumentoPermiso guardado = aplicarCamposYGuardar(permiso, documento, actual, caps, request, null);
        return toResponse(guardado);
    }

    private DocumentoPermiso aplicarCamposYGuardar(
            DocumentoPermiso target,
            Documento documento,
            Usuario actual,
            Capacidades caps,
            DocumentoPermisoRequest request,
            String operacion
    ) {
        target.setPuedeVer(caps.ver());
        target.setPuedeDescargar(caps.descargar());
        target.setPuedeEditar(caps.editar());
        target.setMotivo(request.motivo() != null ? request.motivo().trim() : null);
        target.setOtorgadoPor(actual);
        target.setExpiraEn(request.expiraEn());
        target.setActivo(Boolean.TRUE);

        DocumentoPermiso guardado = permisoRepository.saveAndFlush(target);

        Map<String, Object> detalles = new java.util.LinkedHashMap<>();
        detalles.put("documentoCodigo", documento.getCodigo());
        detalles.put("destinatarioTipo", guardado.getUsuario() != null ? "USUARIO" : "DEPARTAMENTO");
        detalles.put("destinatarioId", guardado.getUsuario() != null
                ? guardado.getUsuario().getId()
                : guardado.getDepartamento().getId());
        detalles.put("puedeVer", caps.ver());
        detalles.put("puedeDescargar", caps.descargar());
        detalles.put("puedeEditar", caps.editar());
        if (operacion != null) {
            detalles.put("operacion", operacion);
        }

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.PERMISO_OTORGADO,
                "DOCUMENTO_PERMISO",
                guardado.getId(),
                detalles
        );
        return guardado;
    }

    private Capacidades validarYNormalizarCapacidades(DocumentoPermisoRequest request) {
        boolean ver = request.puedeVer() == null || request.puedeVer();
        boolean descargar = request.puedeDescargar() == null || request.puedeDescargar();
        boolean editar = Boolean.TRUE.equals(request.puedeEditar());

        if (!ver && !descargar && !editar) {
            throw new BusinessRuleException("Debe habilitar al menos un permiso (ver, descargar o editar)");
        }
        return new Capacidades(ver, descargar, editar);
    }

    private Destinatario resolverDestinatario(DocumentoPermisoRequest request) {
        if (request.usuarioId() != null) {
            Usuario destino = usuarioRepository.findByIdAndEliminadoEnIsNull(request.usuarioId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Usuario destinatario no encontrado con id: " + request.usuarioId()));
            return new Destinatario(destino, null);
        }
        Departamento depto = departamentoRepository.findByIdAndEliminadoEnIsNull(request.departamentoId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Departamento destinatario no encontrado con id: " + request.departamentoId()));
        return new Destinatario(null, depto);
    }

    private Optional<DocumentoPermiso> buscarPermisoPorDestinatario(Long documentoId, Destinatario destino) {
        if (destino.usuario() != null) {
            return permisoRepository.findByDocumentoIdAndUsuarioId(documentoId, destino.usuario().getId());
        }
        return permisoRepository.findByDocumentoIdAndDepartamentoId(documentoId, destino.departamento().getId());
    }

    private void validarPermisoNoEsPropioNiCreador(
            Documento documento,
            Usuario actual,
            DocumentoPermiso permiso,
            String accionVerbo
    ) {
        if (permiso.getUsuario() != null && Objects.equals(permiso.getUsuario().getId(), actual.getId())) {
            throw new BusinessRuleException("No puedes " + accionVerbo + " tus propios permisos");
        }
        if (esPermisoProtegidoDelCreador(documento, permiso)) {
            throw new BusinessRuleException("No se puede " + accionVerbo + " el permiso del creador del documento");
        }
    }

    private void validarDestinatarioPermitido(Documento documento, Usuario actual, Destinatario destino) {
        if (destino.usuario() == null) {
            return;
        }
        Long targetUserId = destino.usuario().getId();
        if (Objects.equals(targetUserId, actual.getId())) {
            throw new BusinessRuleException("No puedes asignarte permisos a ti mismo");
        }
        if (documento.getRegistradoPor() != null
                && Objects.equals(targetUserId, documento.getRegistradoPor().getId())
                && creadorTieneAccesoProtegido(documento)) {
            throw new BusinessRuleException("El creador del documento ya cuenta con acceso protegido");
        }
    }

    private boolean esPermisoProtegidoDelCreador(Documento documento, DocumentoPermiso permiso) {
        return permiso.getUsuario() != null
                && documento.getRegistradoPor() != null
                && Objects.equals(permiso.getUsuario().getId(), documento.getRegistradoPor().getId())
                && creadorTieneAccesoProtegido(documento);
    }

    private boolean creadorTieneAccesoProtegido(Documento documento) {
        Usuario creador = documento.getRegistradoPor();
        if (creador == null) {
            return false;
        }
        NivelConfidencialidad nivel = documento.getNivelConfidencialidad();
        if (nivel == NivelConfidencialidad.CONFIDENCIAL || nivel == NivelConfidencialidad.RESTRINGIDO) {
            return true;
        }
        boolean esAdminTi = creador.getRoles().stream()
                .map(Rol::getNombre)
                .anyMatch(DocumentoAuthorizationService.ROL_ADMIN_TI::equals);
        if (esAdminTi) {
            return true;
        }
        return creador.getDepartamento() != null
                && documento.getDepartamento() != null
                && Objects.equals(creador.getDepartamento().getId(), documento.getDepartamento().getId())
                && creador.getRoles().stream()
                        .map(Rol::getNombre)
                        .anyMatch(DocumentoAuthorizationService.ROL_RESPONSABLE_AREA::equals);
    }

    private record Capacidades(boolean ver, boolean descargar, boolean editar) {
    }

    private record Destinatario(Usuario usuario, Departamento departamento) {
    }

    private Documento buscarDocumento(Long documentoId) {
        Documento doc = documentoRepository.findByIdAndEliminadoEnIsNull(documentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Documento no encontrado con id: " + documentoId));
        if (doc.getEstado() == EstadoDocumento.ELIMINADO) {
            throw new ResourceNotFoundException("Documento no encontrado con id: " + documentoId);
        }
        return doc;
    }

    private DocumentoPermisoResponse toResponse(DocumentoPermiso p) {
        return new DocumentoPermisoResponse(
                p.getId(),
                p.getDocumento().getId(),
                p.getUsuario() != null ? p.getUsuario().getId() : null,
                p.getUsuario() != null ? p.getUsuario().getUsername() : null,
                p.getDepartamento() != null ? p.getDepartamento().getId() : null,
                p.getDepartamento() != null ? p.getDepartamento().getNombre() : null,
                p.getPuedeVer(),
                p.getPuedeDescargar(),
                p.getPuedeEditar(),
                p.getMotivo(),
                p.getOtorgadoPor().getUsername(),
                p.getExpiraEn(),
                p.getActivo(),
                p.getCreadoEn()
        );
    }
}