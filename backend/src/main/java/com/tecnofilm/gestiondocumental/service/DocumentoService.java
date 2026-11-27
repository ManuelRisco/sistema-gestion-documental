package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoCreateRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoFiltroRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoUpdateRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoVersionResponse;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoPermiso;
import com.tecnofilm.gestiondocumental.entity.Etiqueta;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.entity.enums.OrigenRegistro;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.mapper.DocumentoMapper;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoSpecification;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.EtiquetaRepository;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class DocumentoService {

    private final DocumentoRepository documentoRepository;
    private final CategoriaDocumentoRepository categoriaRepository;
    private final DepartamentoRepository departamentoRepository;
    private final EtiquetaRepository etiquetaRepository;
    private final DocumentoVersionRepository versionRepository;
    private final DocumentoPermisoRepository permisoRepository;
    private final CodigoDocumentoService codigoDocumentoService;
    private final DocumentoVersionService documentoVersionService;
    private final DocumentoPermisoService documentoPermisoService;
    private final CurrentUserService currentUserService;
    private final DocumentoAuthorizationService authorizationService;
    private final AuditService auditService;
    private final DocumentoMapper documentoMapper;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public PageResponse<DocumentoResponse> listar(Pageable pageable) {
        return buscar(null, pageable);
    }

    @Transactional(readOnly = true)
    public PageResponse<DocumentoResponse> buscar(DocumentoFiltroRequest filtro, Pageable pageable) {
        Usuario actual = currentUserService.getCurrentUser();
        Specification<Documento> spec = DocumentoSpecification.conFiltros(filtro)
                .and(authorizationService.especificacionVisiblePara(actual));

        Page<Documento> page = documentoRepository.findAll(spec, pageable);
        return PageResponse.from(page.map(documentoMapper::toResponse));
    }

    @Transactional
    public DocumentoResponse obtenerPorId(Long id) {
        Documento documento = buscarNoEliminado(id);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeVer(documento, actual);

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.VISUALIZACION_DOCUMENTO,
                "DOCUMENTO",
                documento.getId(),
                Map.of("codigo", documento.getCodigo(), "vista", "DETALLE_METADATOS")
        );

        return documentoMapper.toResponse(documento);
    }

    @Transactional
    public DocumentoResponse crear(DocumentoCreateRequest request) {
        Usuario registrador = currentUserService.getCurrentUser();
        Documento guardado = crearEntidadDocumento(request, registrador);
        return documentoMapper.toResponse(guardado);
    }

    @Transactional
    public DocumentoResponse crearConArchivo(
            DocumentoCreateRequest request,
            MultipartFile archivo,
            String comentarioVersion,
            boolean confirmarDuplicado
    ) {
        return crearConArchivo(request, archivo, comentarioVersion, confirmarDuplicado, null);
    }

    @Transactional
    public DocumentoResponse crearConArchivo(
            DocumentoCreateRequest request,
            MultipartFile archivo,
            String comentarioVersion,
            boolean confirmarDuplicado,
            String analysisId
    ) {
        Usuario registrador = currentUserService.getCurrentUser();
        Documento guardado = crearEntidadDocumento(request, registrador);
        documentoVersionService.registrarVersionInicial(
                guardado, archivo, comentarioVersion, confirmarDuplicado, registrador, analysisId);
        return documentoMapper.toResponse(guardado);
    }

    @Transactional
    public DocumentoResponse actualizar(Long id, DocumentoUpdateRequest request) {
        Documento documento = buscarNoEliminado(id);
        Usuario modificador = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeEditar(documento, modificador);

        if (documento.getEstado() == EstadoDocumento.ARCHIVADO) {
            throw new BusinessRuleException(
                    "No se pueden editar los metadatos de un documento archivado. Desarchívelo primero.");
        }

        CategoriaDocumento categoria = buscarCategoriaActiva(request.categoriaId());
        String metadatosValidados = validarJsonOpcional(request.metadatosExtra());

        documento.setNombre(request.nombre().trim());
        documento.setDescripcion(trimToNull(request.descripcion()));
        documento.setCategoria(categoria);
        documento.setFechaDocumento(request.fechaDocumento());
        documento.setNumeroDocumento(trimToNull(request.numeroDocumento()));
        documento.setProveedor(trimToNull(request.proveedor()));
        documento.setRucEmisor(trimToNull(request.rucEmisor()));
        documento.setNivelConfidencialidad(request.nivelConfidencialidad());
        if (request.conservarOriginalFisico() != null) {
            documento.setConservarOriginalFisico(request.conservarOriginalFisico());
        }
        documento.setUbicacionFisica(trimToNull(request.ubicacionFisica()));
        documento.setMetadatosExtra(metadatosValidados);
        if (request.etiquetaIds() != null) {
            documento.setEtiquetas(resolverEtiquetas(request.etiquetaIds()));
        }
        documento.setModificadoPor(modificador);

        Documento guardado = documentoRepository.save(documento);
        auditService.registrarEvento(
                modificador,
                modificador.getUsername(),
                guardado,
                AuditAction.ACTUALIZACION_DOCUMENTO,
                "DOCUMENTO",
                guardado.getId(),
                Map.of("codigo", guardado.getCodigo())
        );

        return documentoMapper.toResponse(guardado);
    }

    @Transactional
    public DocumentoResponse archivar(Long id) {
        Documento documento = buscarNoEliminado(id);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeArchivarOEliminar(documento, actual, "ARCHIVAR");

        if (documento.getEstado() == EstadoDocumento.ARCHIVADO) {
            throw new BusinessRuleException("El documento ya se encuentra archivado");
        }
        documento.setEstado(EstadoDocumento.ARCHIVADO);
        documento.setModificadoPor(actual);

        Documento guardado = documentoRepository.save(documento);
        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                guardado,
                AuditAction.ARCHIVADO_DOCUMENTO,
                "DOCUMENTO",
                guardado.getId(),
                Map.of("codigo", guardado.getCodigo())
        );

        return documentoMapper.toResponse(guardado);
    }

    @Transactional
    public DocumentoResponse desarchivar(Long id) {
        Documento documento = buscarNoEliminado(id);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeArchivarOEliminar(documento, actual, "DESARCHIVAR");

        if (documento.getEstado() != EstadoDocumento.ARCHIVADO) {
            throw new BusinessRuleException("Solo se pueden desarchivar documentos en estado ARCHIVADO");
        }
        documento.setEstado(EstadoDocumento.ACTIVO);
        documento.setModificadoPor(actual);

        Documento guardado = documentoRepository.save(documento);
        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                guardado,
                AuditAction.DESARCHIVADO_DOCUMENTO,
                "DOCUMENTO",
                guardado.getId(),
                Map.of("codigo", guardado.getCodigo())
        );

        return documentoMapper.toResponse(guardado);
    }

    @Transactional
    public void eliminarLogico(Long id) {
        Documento documento = buscarNoEliminado(id);
        Usuario usuarioActual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeArchivarOEliminar(documento, usuarioActual, "ELIMINAR");

        documento.setEstado(EstadoDocumento.ELIMINADO);
        documento.setEliminadoEn(LocalDateTime.now());
        documento.setEliminadoPor(usuarioActual);
        documento.setModificadoPor(usuarioActual);
        documentoRepository.save(documento);

        auditService.registrarEvento(
                usuarioActual,
                usuarioActual.getUsername(),
                documento,
                AuditAction.ELIMINACION_DOCUMENTO,
                "DOCUMENTO",
                documento.getId(),
                Map.of("codigo", documento.getCodigo())
        );
    }

    @Transactional
    public List<DocumentoVersionResponse> listarVersiones(Long documentoId) {
        Documento documento = buscarNoEliminado(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeVer(documento, actual);

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.CONSULTA_VERSIONES,
                "DOCUMENTO",
                documento.getId(),
                Map.of("codigo", documento.getCodigo())
        );

        return versionRepository.findAllByDocumentoIdOrderByNumeroVersionDesc(documentoId)
                .stream()
                .map(documentoVersionService::toVersionResponse)
                .toList();
    }

    private Documento crearEntidadDocumento(DocumentoCreateRequest request, Usuario registrador) {
        authorizationService.verificarPuedeCrear(request.departamentoId(), registrador);

        Departamento departamento = departamentoRepository.findByIdAndEliminadoEnIsNull(request.departamentoId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Departamento no encontrado con id: " + request.departamentoId()));
        if (!Boolean.TRUE.equals(departamento.getActivo())) {
            throw new BusinessRuleException("El departamento seleccionado se encuentra inactivo");
        }

        CategoriaDocumento categoria = buscarCategoriaActiva(request.categoriaId());
        String metadatosValidados = validarJsonOpcional(request.metadatosExtra());
        Set<Etiqueta> etiquetas = resolverEtiquetas(request.etiquetaIds());

        NivelConfidencialidad nivel = request.nivelConfidencialidad() != null
                ? request.nivelConfidencialidad()
                : NivelConfidencialidad.DEPARTAMENTAL;

        short anioCodigo = (short) request.fechaDocumento().getYear();
        String codigoUnico = codigoDocumentoService.generarSiguienteCodigo(departamento, anioCodigo);

        Documento documento = Documento.builder()
                .codigo(codigoUnico)
                .nombre(request.nombre().trim())
                .descripcion(trimToNull(request.descripcion()))
                .categoria(categoria)
                .departamento(departamento)
                .fechaDocumento(request.fechaDocumento())
                .numeroDocumento(trimToNull(request.numeroDocumento()))
                .proveedor(trimToNull(request.proveedor()))
                .rucEmisor(trimToNull(request.rucEmisor()))
                .nivelConfidencialidad(nivel)
                .estado(EstadoDocumento.ACTIVO)
                .origenRegistro(request.origenRegistro() != null
                        ? request.origenRegistro()
                        : OrigenRegistro.NUEVO_DOCUMENTO)
                .conservarOriginalFisico(request.conservarOriginalFisico() != null
                        ? request.conservarOriginalFisico()
                        : Boolean.FALSE)
                .ubicacionFisica(trimToNull(request.ubicacionFisica()))
                .metadatosExtra(metadatosValidados)
                .versionActual(1)
                .registradoPor(registrador)
                .etiquetas(etiquetas)
                .build();

        Documento guardado = documentoRepository.save(documento);

        boolean esRestringido = nivel == NivelConfidencialidad.RESTRINGIDO;
        boolean esConfidencialSinAccesoAuto = nivel == NivelConfidencialidad.CONFIDENCIAL
                && registrador.getRoles().stream()
                .noneMatch(r -> DocumentoAuthorizationService.ROL_RESPONSABLE_AREA.equals(r.getNombre())
                        && registrador.getDepartamento().getId().equals(departamento.getId()));
        if (esRestringido || esConfidencialSinAccesoAuto) {
            permisoRepository.saveAndFlush(DocumentoPermiso.builder()
                    .documento(guardado)
                    .usuario(registrador)
                    .puedeVer(Boolean.TRUE)
                    .puedeDescargar(Boolean.TRUE)
                    .puedeEditar(Boolean.TRUE)
                    .motivo("Acceso automático para el usuario registrador")
                    .otorgadoPor(registrador)
                    .activo(Boolean.TRUE)
                    .build());
        }

        if (request.permisosIniciales() != null && !request.permisosIniciales().isEmpty()) {
            documentoPermisoService.otorgarPermisosIniciales(guardado, registrador, request.permisosIniciales());
        }

        auditService.registrarEvento(
                registrador,
                registrador.getUsername(),
                guardado,
                AuditAction.CREACION_DOCUMENTO,
                "DOCUMENTO",
                guardado.getId(),
                Map.of(
                        "codigo", guardado.getCodigo(),
                        "departamentoCodigo", departamento.getCodigo(),
                        "nivelConfidencialidad", guardado.getNivelConfidencialidad().name()
                )
        );
        return guardado;
    }

    private Documento buscarNoEliminado(Long id) {
        Documento documento = documentoRepository.findByIdAndEliminadoEnIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Documento no encontrado con id: " + id));
        if (documento.getEstado() == EstadoDocumento.ELIMINADO) {
            throw new ResourceNotFoundException("Documento no encontrado con id: " + id);
        }
        return documento;
    }

    private CategoriaDocumento buscarCategoriaActiva(Long categoriaId) {
        CategoriaDocumento categoria = categoriaRepository.findByIdAndEliminadoEnIsNull(categoriaId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Categoría documental no encontrada con id: " + categoriaId));
        if (!Boolean.TRUE.equals(categoria.getActivo())) {
            throw new BusinessRuleException("La categoría seleccionada se encuentra inactiva");
        }
        return categoria;
    }

    private Set<Etiqueta> resolverEtiquetas(Set<Long> etiquetaIds) {
        if (etiquetaIds == null || etiquetaIds.isEmpty()) {
            return new HashSet<>();
        }
        List<Etiqueta> encontradas = etiquetaRepository.findAllById(etiquetaIds);
        if (encontradas.size() != etiquetaIds.size()) {
            throw new ResourceNotFoundException("Una o más etiquetas indicadas no existen");
        }
        boolean hayInactivas = encontradas.stream().anyMatch(e -> !Boolean.TRUE.equals(e.getActivo()));
        if (hayInactivas) {
            throw new BusinessRuleException("No se pueden asignar etiquetas inactivas");
        }
        return new HashSet<>(encontradas);
    }

    private String validarJsonOpcional(String json) {
        String trimmed = trimToNull(json);
        if (trimmed == null) {
            return null;
        }
        try {
            objectMapper.readTree(trimmed);
            return trimmed;
        } catch (JacksonException ex) {
            throw new BusinessRuleException("El campo metadatosExtra debe contener un JSON válido");
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
