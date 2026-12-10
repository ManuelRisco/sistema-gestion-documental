package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.dto.documento.ArchivoDescargaPayload;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoVersionResponse;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.exception.AccessDeniedBusinessException;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.DuplicateFileContentException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.ocr.OcrAsyncService;
import com.tecnofilm.gestiondocumental.ocr.OcrExtractionResult;
import com.tecnofilm.gestiondocumental.ocr.OcrStateService;
import com.tecnofilm.gestiondocumental.ocr.PreliminaryAnalysisCacheService;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import com.tecnofilm.gestiondocumental.storage.FileStorageService;
import com.tecnofilm.gestiondocumental.storage.FileValidationService;
import com.tecnofilm.gestiondocumental.storage.Sha256Service;
import com.tecnofilm.gestiondocumental.storage.StoredFileInfo;
import com.tecnofilm.gestiondocumental.storage.ValidatedFileInfo;
import com.tecnofilm.gestiondocumental.storage.antivirus.AntivirusScanResult;
import com.tecnofilm.gestiondocumental.storage.antivirus.AntivirusScanner;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Administra el ciclo de vida de versiones documentales inmutables:
 * validación, SHA-256, detección de duplicados, almacenamiento físico con compensación,
 * análisis antivirus y streaming seguro para visualización/descarga.
 */
@Service
@RequiredArgsConstructor
public class DocumentoVersionService {

    private static final Set<String> MIME_PREVISUALIZABLES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/tiff"
    );

    private final DocumentoRepository documentoRepository;
    private final DocumentoVersionRepository versionRepository;
    private final FileValidationService fileValidationService;
    private final Sha256Service sha256Service;
    private final FileStorageService fileStorageService;
    private final AntivirusScanner antivirusScanner;
    private final DocumentoAuthorizationService authorizationService;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;
    private final OcrStateService ocrStateService;
    private final OcrAsyncService ocrAsyncService;
    private final PreliminaryAnalysisCacheService preliminaryAnalysisCacheService;
    private final AppProperties appProperties;

    @Transactional
    public DocumentoVersionResponse registrarVersionInicial(
            Documento documento,
            MultipartFile archivo,
            String comentarioVersion,
            boolean confirmarDuplicado,
            Usuario actual
    ) {
        return registrarVersionInicial(documento, archivo, comentarioVersion, confirmarDuplicado, actual, null);
    }

    @Transactional
    public DocumentoVersionResponse registrarVersionInicial(
            Documento documento,
            MultipartFile archivo,
            String comentarioVersion,
            boolean confirmarDuplicado,
            Usuario actual,
            String analysisId
    ) {
        ResultadoAlmacenamiento almacenado = validarAlmacenarYEscanear(
                archivo, actual, documento.getId(), confirmarDuplicado);

        DocumentoVersion version = construirEntidadVersion(
                documento, 1, comentarioVersion, almacenado, actual);
        DocumentoVersion guardada = versionRepository.save(version);

        Optional<OcrExtractionResult> cachedAnalysis = preliminaryAnalysisCacheService.consumeIfMatches(
                analysisId,
                actual.getId(),
                almacenado.stored().sha256(),
                documento
        );
        if (cachedAnalysis.isPresent()) {
            ocrStateService.crearCompletadoDesdeAnalisis(documento, guardada, cachedAnalysis.get(), actual);
        } else {
            OcrResultado ocr = ocrStateService.crearPendienteParaVersion(documento, guardada);
            if (appProperties.getOcr().isEnabled() && appProperties.getOcr().isAutoTriggerOnUpload()) {
                ocrAsyncService.programarDespuesDeCommit(ocr.getId());
            }
        }

        if (almacenado.duplicadoConfirmado()) {
            auditService.registrarEvento(
                    actual,
                    actual.getUsername(),
                    documento,
                    AuditAction.DUPLICADO_CONFIRMADO,
                    "DOCUMENTO_VERSION",
                    guardada.getId(),
                    Map.of("codigo", documento.getCodigo(), "sha256", almacenado.stored().sha256())
            );
        }

        return toVersionResponse(guardada);
    }

    @Transactional
    public DocumentoVersionResponse crearNuevaVersion(
            Long documentoId,
            MultipartFile archivo,
            String comentarioVersion,
            boolean confirmarDuplicado
    ) {
        Documento documento = documentoRepository.findForUpdateByIdAndEliminadoEnIsNull(documentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Documento no encontrado con id: " + documentoId));
        if (documento.getEstado() == EstadoDocumento.ELIMINADO) {
            throw new ResourceNotFoundException("Documento no encontrado con id: " + documentoId);
        }
        if (documento.getEstado() == EstadoDocumento.ARCHIVADO) {
            throw new BusinessRuleException(
                    "No se pueden subir nuevas versiones a un documento archivado. Desarchívelo primero.");
        }

        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeEditar(documento, actual);

        ResultadoAlmacenamiento almacenado = validarAlmacenarYEscanear(
                archivo, actual, documentoId, confirmarDuplicado);

        versionRepository.findByDocumentoIdAndEsActualTrue(documentoId).ifPresent(anterior -> {
            anterior.setEsActual(Boolean.FALSE);
            versionRepository.saveAndFlush(anterior);
        });

        int siguienteNumero = versionRepository.findMaxNumeroVersionByDocumentoId(documentoId) + 1;
        DocumentoVersion nuevaVersion = construirEntidadVersion(
                documento, siguienteNumero, comentarioVersion, almacenado, actual);
        DocumentoVersion guardada = versionRepository.save(nuevaVersion);

        documento.setVersionActual(siguienteNumero);
        documento.setModificadoPor(actual);
        documentoRepository.save(documento);

        OcrResultado ocr = ocrStateService.crearPendienteParaVersion(documento, guardada);
        if (appProperties.getOcr().isEnabled() && appProperties.getOcr().isAutoTriggerOnUpload()) {
            ocrAsyncService.programarDespuesDeCommit(ocr.getId());
        }

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.NUEVA_VERSION_DOCUMENTO,
                "DOCUMENTO_VERSION",
                guardada.getId(),
                Map.of(
                        "codigo", documento.getCodigo(),
                        "numeroVersion", siguienteNumero,
                        "sha256", almacenado.stored().sha256()
                )
        );

        if (almacenado.duplicadoConfirmado()) {
            auditService.registrarEvento(
                    actual,
                    actual.getUsername(),
                    documento,
                    AuditAction.DUPLICADO_CONFIRMADO,
                    "DOCUMENTO_VERSION",
                    guardada.getId(),
                    Map.of("codigo", documento.getCodigo(), "sha256", almacenado.stored().sha256())
            );
        }

        return toVersionResponse(guardada);
    }

    @Transactional
    public ArchivoDescargaPayload prepararDescargaVersionActual(Long documentoId, boolean preview) {
        Documento documento = buscarDocumentoActivo(documentoId);
        DocumentoVersion version = versionRepository.findByDocumentoIdAndEsActualTrue(documentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El documento aún no tiene una versión de archivo cargada"));
        return prepararDescarga(documento, version, preview);
    }

    @Transactional
    public ArchivoDescargaPayload prepararDescargaVersionEspecifica(Long documentoId, Long versionId, boolean preview) {
        Documento documento = buscarDocumentoActivo(documentoId);
        DocumentoVersion version = versionRepository.findByIdAndDocumentoId(versionId, documentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Versión documental no encontrada para este documento"));
        return prepararDescarga(documento, version, preview);
    }

    public DocumentoVersionResponse toVersionResponse(DocumentoVersion v) {
        return new DocumentoVersionResponse(
                v.getId(),
                v.getNumeroVersion(),
                v.getNombreOriginal(),
                v.getTipoMime(),
                v.getExtension(),
                v.getTamanoBytes(),
                v.getSha256(),
                v.getComentarioVersion(),
                v.getEsActual(),
                v.getEstadoAntivirus(),
                v.getSubidoPor().getUsername(),
                v.getCreadoEn()
        );
    }

    private ArchivoDescargaPayload prepararDescarga(Documento documento, DocumentoVersion version, boolean preview) {
        Usuario actual = currentUserService.getCurrentUser();
        boolean inline = preview && MIME_PREVISUALIZABLES.contains(version.getTipoMime());

        if (inline) {
            authorizationService.verificarPuedeVer(documento, actual);
        } else {
            authorizationService.verificarPuedeDescargar(documento, actual);
        }

        validarEstadoAntivirusParaLectura(documento, version, actual);

        Resource resource;
        try {
            resource = fileStorageService.loadAsResource(version.getRutaRelativa());
        } catch (ResourceNotFoundException ex) {
            auditService.registrarEventoSeguridad(
                    actual.getId(),
                    actual.getUsername(),
                    documento.getId(),
                    AuditAction.ERROR_ALMACENAMIENTO,
                    "DOCUMENTO_VERSION",
                    version.getId(),
                    Map.of("codigo", documento.getCodigo(), "motivo", "ARCHIVO_FISICO_NO_ENCONTRADO")
            );
            throw ex;
        }

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                inline ? AuditAction.VISUALIZACION_DOCUMENTO : AuditAction.DESCARGA_DOCUMENTO,
                "DOCUMENTO_VERSION",
                version.getId(),
                Map.of(
                        "codigo", documento.getCodigo(),
                        "numeroVersion", version.getNumeroVersion(),
                        "preview", inline
                )
        );

        return new ArchivoDescargaPayload(
                resource,
                version.getNombreOriginal(),
                version.getTipoMime(),
                version.getTamanoBytes(),
                inline
        );
    }

    private void validarEstadoAntivirusParaLectura(Documento documento, DocumentoVersion version, Usuario actual) {
        EstadoAntivirus estado = version.getEstadoAntivirus();
        if (estado == EstadoAntivirus.INFECTADO) {
            auditService.registrarEventoSeguridad(
                    actual.getId(),
                    actual.getUsername(),
                    documento.getId(),
                    AuditAction.ACCESO_DENEGADO,
                    "DOCUMENTO_VERSION",
                    version.getId(),
                    Map.of("motivo", "ARCHIVO_INFECTADO_EN_CUARENTENA")
            );
            throw new AccessDeniedBusinessException(
                    "Acceso bloqueado: el archivo fue marcado como infectado por el antivirus");
        }
        if (estado == EstadoAntivirus.PENDIENTE || estado == EstadoAntivirus.ERROR) {
            throw new AccessDeniedBusinessException(
                    "Acceso bloqueado: el archivo no completó satisfactoriamente la verificación antivirus");
        }
        if (appProperties.getAntivirus().isRequireVerified() && estado != EstadoAntivirus.LIMPIO) {
            throw new AccessDeniedBusinessException(
                    "Política de seguridad: el archivo requiere verificación antivirus LIMPIO antes de su acceso");
        }
    }

    private ResultadoAlmacenamiento validarAlmacenarYEscanear(
            MultipartFile archivo,
            Usuario actual,
            Long documentoId,
            boolean confirmarDuplicado
    ) {
        ValidatedFileInfo validated = fileValidationService.validate(archivo);
        String sha256 = sha256Service.calculate(archivo);

        List<DocumentoVersion> coincidencias = versionRepository.findActivasBySha256(sha256);
        boolean hayDuplicado = !coincidencias.isEmpty();
        if (hayDuplicado && !confirmarDuplicado) {
            List<String> codigosVisibles = coincidencias.stream()
                    .map(DocumentoVersion::getDocumento)
                    .filter(doc -> authorizationService.puedeVerSilencioso(doc, actual))
                    .map(Documento::getCodigo)
                    .distinct()
                    .toList();

            throw new DuplicateFileContentException(
                    "Se detectó un archivo con contenido idéntico (SHA-256) ya registrado en el sistema. "
                            + "Confirme si desea continuar creando una copia independiente.",
                    sha256,
                    coincidencias.size(),
                    codigosVisibles
            );
        }

        StoredFileInfo stored = fileStorageService.store(archivo, validated, sha256);
        registrarCompensacionRollback(stored.rutaRelativa());

        Path storedPath = fileStorageService.resolveSafePath(stored.rutaRelativa());
        AntivirusScanResult scanResult = antivirusScanner.scan(storedPath, stored.nombreOriginalSanitizado());

        if (scanResult.estado() == EstadoAntivirus.INFECTADO) {
            fileStorageService.moveToQuarantine(stored.rutaRelativa());
            auditService.registrarEventoSeguridad(
                    actual.getId(),
                    actual.getUsername(),
                    documentoId,
                    AuditAction.ARCHIVO_INFECTADO_DETECTADO,
                    "ALMACENAMIENTO",
                    documentoId,
                    Map.of(
                            "nombreOriginal", stored.nombreOriginalSanitizado(),
                            "sha256", sha256,
                            "detalle", scanResult.detalle()
                    )
            );
            throw new BusinessRuleException(
                    "El archivo fue rechazado por detección de amenaza antivirus y aislado en cuarentena");
        }

        if (appProperties.getAntivirus().isRequireVerified() && scanResult.estado() != EstadoAntivirus.LIMPIO) {
            fileStorageService.deleteSilently(stored.rutaRelativa());
            auditService.registrarEventoSeguridad(
                    actual.getId(),
                    actual.getUsername(),
                    documentoId,
                    AuditAction.ERROR_ALMACENAMIENTO,
                    "ANTIVIRUS",
                    documentoId,
                    Map.of("estado", scanResult.estado().name(), "detalle", scanResult.detalle())
            );
            throw new BusinessRuleException(
                    "Política de seguridad: se requiere un motor antivirus operativo con resultado LIMPIO");
        }

        return new ResultadoAlmacenamiento(stored, scanResult, hayDuplicado);
    }

    private void registrarCompensacionRollback(String rutaRelativa) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        fileStorageService.deleteSilently(rutaRelativa);
                    }
                }
            });
        }
    }

    private DocumentoVersion construirEntidadVersion(
            Documento documento,
            int numeroVersion,
            String comentarioVersion,
            ResultadoAlmacenamiento almacenado,
            Usuario actual
    ) {
        StoredFileInfo stored = almacenado.stored();
        AntivirusScanResult scan = almacenado.scanResult();
        LocalDateTime fechaScan = scan.estado() != EstadoAntivirus.NO_ESCANEADO ? LocalDateTime.now() : null;

        return DocumentoVersion.builder()
                .documento(documento)
                .numeroVersion(numeroVersion)
                .nombreOriginal(stored.nombreOriginalSanitizado())
                .nombreInterno(stored.nombreInterno())
                .rutaRelativa(stored.rutaRelativa())
                .tipoMime(stored.tipoMimeReal())
                .extension(stored.extension())
                .tamanoBytes(stored.tamanoBytes())
                .sha256(stored.sha256())
                .comentarioVersion(comentarioVersion != null && !comentarioVersion.isBlank()
                        ? comentarioVersion.trim() : null)
                .esActual(Boolean.TRUE)
                .estadoAntivirus(scan.estado())
                .antivirusEscaneadoEn(fechaScan)
                .antivirusDetalle(scan.detalle())
                .subidoPor(actual)
                .build();
    }

    private Documento buscarDocumentoActivo(Long id) {
        Documento documento = documentoRepository.findByIdAndEliminadoEnIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Documento no encontrado con id: " + id));
        if (documento.getEstado() == EstadoDocumento.ELIMINADO) {
            throw new ResourceNotFoundException("Documento no encontrado con id: " + id);
        }
        return documento;
    }

    private record ResultadoAlmacenamiento(
            StoredFileInfo stored,
            AntivirusScanResult scanResult,
            boolean duplicadoConfirmado
    ) {
    }
}
