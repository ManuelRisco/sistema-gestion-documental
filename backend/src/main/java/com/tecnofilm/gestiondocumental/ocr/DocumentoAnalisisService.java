package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.dto.ocr.DocumentoMetadataSugeridaResponse;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import com.tecnofilm.gestiondocumental.storage.FileValidationService;
import com.tecnofilm.gestiondocumental.storage.Sha256Service;
import com.tecnofilm.gestiondocumental.storage.ValidatedFileInfo;
import com.tecnofilm.gestiondocumental.storage.antivirus.AntivirusScanResult;
import com.tecnofilm.gestiondocumental.storage.antivirus.AntivirusScanner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Orquesta el análisis preliminar seguro de archivos PDF e imágenes antes del registro definitivo:
 * valida seguridad (MIME, tamaño, antivirus), extrae texto vía PDFBox/Tesseract, identifica
 * metadatos estructurados locales y persiste el resultado en MariaDB por SHA-256 + analysisId.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentoAnalisisService {

    private static final Set<String> MIME_ANALIZABLES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/tiff"
    );

    private final CurrentUserService currentUserService;
    private final DocumentoAuthorizationService authorizationService;
    private final FileValidationService fileValidationService;
    private final Sha256Service sha256Service;
    private final AntivirusScanner antivirusScanner;
    private final PdfExtractionService pdfExtractionService;
    private final TesseractOcrEngine tesseractOcrEngine;
    private final DocumentoMetadataExtractionService metadataExtractionService;
    private final PreliminaryAnalysisCacheService cacheService;
    private final AuditService auditService;
    private final AppProperties appProperties;

    public DocumentoMetadataSugeridaResponse analizar(MultipartFile archivo) {
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeSubirOAnalizar(actual);

        ValidatedFileInfo validated = fileValidationService.validate(archivo);
        if (!MIME_ANALIZABLES.contains(validated.tipoMimeReal())) {
            throw new BusinessRuleException(
                    "El análisis automático solo admite documentos PDF e imágenes (JPG, PNG, TIFF)");
        }

        String sha256 = sha256Service.calculate(archivo);
        Path tempPath = cacheService.storeTempFile(archivo, validated);

        OcrExtractionResult ocrResult;
        String analysisId = null;
        boolean extractionSucceeded = false;
        boolean reusedFromDb = false;
        String extractionWarning = null;

        try {
            AntivirusScanResult scanResult = antivirusScanner.scan(tempPath, validated.nombreOriginalSanitizado());
            if (scanResult.estado() == EstadoAntivirus.INFECTADO) {
                cacheService.moveTempFileToQuarantine(tempPath, validated.nombreOriginalSanitizado());
                auditService.registrarEventoSeguridad(
                        actual.getId(),
                        actual.getUsername(),
                        null,
                        AuditAction.ARCHIVO_INFECTADO_DETECTADO,
                        "DOCUMENTO_ANALISIS",
                        null,
                        Map.of(
                                "nombreOriginal", validated.nombreOriginalSanitizado(),
                                "sha256", sha256,
                                "detalle", scanResult.detalle()
                        )
                );
                throw new BusinessRuleException(
                        "El archivo fue rechazado por detección de amenaza antivirus y aislado en cuarentena");
            }

            if (appProperties.getAntivirus().isRequireVerified() && scanResult.estado() != EstadoAntivirus.LIMPIO) {
                auditService.registrarEventoSeguridad(
                        actual.getId(),
                        actual.getUsername(),
                        null,
                        AuditAction.ERROR_ALMACENAMIENTO,
                        "ANTIVIRUS",
                        null,
                        Map.of("estado", scanResult.estado().name(), "detalle", scanResult.detalle())
                );
                throw new BusinessRuleException(
                        "Política de seguridad: se requiere un motor antivirus operativo con resultado LIMPIO");
            }

            Optional<PreliminaryAnalysisCacheService.ReusableAnalysis> reusable =
                    cacheService.findReusableForAnalysis(
                            actual,
                            sha256,
                            validated.nombreOriginalSanitizado(),
                            validated.tipoMimeReal()
                    );
            if (reusable.isPresent()) {
                ocrResult = reusable.get().extractionResult();
                analysisId = reusable.get().analysisId();
                extractionSucceeded = true;
                reusedFromDb = true;
            } else {
                try {
                    if ("application/pdf".equals(validated.tipoMimeReal())) {
                        ocrResult = pdfExtractionService.extract(tempPath);
                    } else {
                        ocrResult = tesseractOcrEngine.recognizeImageFile(tempPath);
                    }
                    extractionSucceeded = true;
                } catch (RuntimeException ex) {
                    log.warn("Fallo no bloqueante durante extracción preliminar OCR para usuario={}: {}",
                            actual.getUsername(), sanitizeMessage(ex.getMessage()));
                    ocrResult = new OcrExtractionResult("", MetodoExtraccionOcr.NINGUNO, 0, null);
                    extractionWarning = "No se pudo ejecutar la extracción automática sobre el archivo. Ingresa los datos manualmente.";
                }
            }
        } finally {
            cacheService.deleteTempFileSilently(tempPath);
        }

        DocumentoMetadataExtractionService.ExtractedMetadata extracted = metadataExtractionService.extraer(ocrResult);
        if (extractionSucceeded && analysisId == null) {
            analysisId = cacheService.registerResult(
                    actual,
                    sha256,
                    validated.nombreOriginalSanitizado(),
                    validated.tipoMimeReal(),
                    ocrResult
            );
        }

        auditService.registrarEventoSeguridad(
                actual.getId(),
                actual.getUsername(),
                null,
                AuditAction.ANALISIS_PRELIMINAR_DOCUMENTO,
                "DOCUMENTO_ANALISIS",
                null,
                Map.of(
                        "sha256", sha256,
                        "metodoExtraccion", extracted.metodoExtraccion().name(),
                        "camposReconocidos", extracted.camposReconocidos().size(),
                        "reutilizable", analysisId != null,
                        "reutilizadoDeBd", reusedFromDb
                )
        );

        DocumentoMetadataSugeridaResponse response = extracted.toResponse(analysisId, sha256);
        if (extractionWarning != null) {
            List<String> combinedWarnings = new ArrayList<>();
            combinedWarnings.add(extractionWarning);
            combinedWarnings.addAll(response.advertencias());
            return new DocumentoMetadataSugeridaResponse(
                    response.analysisId(),
                    response.sha256(),
                    response.metodoExtraccion(),
                    response.confianzaOcrPromedio(),
                    response.tipoDocumentoDetectado(),
                    response.categoriaSugeridaCodigo(),
                    response.rucEmisor(),
                    response.rucEmisorValido(),
                    response.razonSocialEmisor(),
                    response.serie(),
                    response.correlativo(),
                    response.numeroDocumento(),
                    response.fechaEmision(),
                    response.moneda(),
                    response.baseImponible(),
                    response.igv(),
                    response.importeTotal(),
                    response.clienteTipoDocumento(),
                    response.clienteNumeroDocumento(),
                    response.clienteNombre(),
                    response.camposReconocidos(),
                    response.camposNoReconocidos(),
                    response.confianzaPorCampo(),
                    List.copyOf(combinedWarnings)
            );
        }
        return response;
    }

    private String sanitizeMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "error interno";
        }
        String tempRoot = cacheService.getTempRootPath().toString();
        return raw.replace(tempRoot, "[temporal]");
    }
}
