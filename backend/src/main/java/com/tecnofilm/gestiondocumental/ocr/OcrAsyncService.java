package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Orquestador asíncrono del procesamiento OCR sobre pool dedicado (@Async + ThreadPoolTaskExecutor).
 * Mantiene transacciones cortas separadas de la extracción pesada.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OcrAsyncService {

    private static final Set<String> MIME_OFFICE = Set.of(
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    );

    private static final Set<String> MIME_IMAGEN = Set.of(
            "image/jpeg",
            "image/png",
            "image/tiff"
    );

    private final OcrStateService ocrStateService;
    private final FileStorageService fileStorageService;
    private final PdfExtractionService pdfExtractionService;
    private final TesseractOcrEngine tesseractOcrEngine;
    private final OfficeExtractionService officeExtractionService;
    private final AppProperties appProperties;
    @Qualifier("ocrTaskExecutor")
    private final Executor ocrTaskExecutor;

    public void programarDespuesDeCommit(Long ocrId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    ocrTaskExecutor.execute(() -> procesarSincrono(ocrId));
                }
            });
        } else {
            ocrTaskExecutor.execute(() -> procesarSincrono(ocrId));
        }
    }

    @Async("ocrTaskExecutor")
    public CompletableFuture<Void> procesarAsincrono(Long ocrId) {
        procesarSincrono(ocrId);
        return CompletableFuture.completedFuture(null);
    }

    public void procesarSincrono(Long ocrId) {
        if (!ocrStateService.intentarMarcarProcesando(ocrId)) {
            return;
        }

        OcrStateService.OcrProcessingContext ctx;
        try {
            ctx = ocrStateService.obtenerContextoProcesamiento(ocrId);
        } catch (Exception ex) {
            log.warn("No se pudo obtener el contexto OCR para id {}: {}", ocrId, ex.getMessage());
            return;
        }

        try {
            validarPoliticaAntivirus(ctx);
            ocrStateService.registrarInicio(ctx);

            Path filePath = fileStorageService.resolveSafePath(ctx.rutaRelativa());
            if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
                throw new BusinessRuleException("El archivo físico no se encuentra disponible para extracción OCR");
            }

            OcrExtractionResult result = ejecutarExtraccion(filePath, ctx.tipoMime());
            ocrStateService.marcarCompletado(ocrId, result);
        } catch (Exception ex) {
            log.warn("Error procesando OCR id={} documento={}: {}", ocrId, ctx.documentoCodigo(), ex.getMessage());
            ocrStateService.marcarError(ocrId, sanitizeErrorMessage(ex.getMessage()));
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recuperarPendientesTrasReinicio() {
        if (!appProperties.getOcr().isEnabled() || !appProperties.getOcr().isRecoveryEnabled()) {
            return;
        }
        List<Long> recuperados = ocrStateService.recuperarRegistrosInterrumpidos();
        if (!recuperados.isEmpty()) {
            log.info("Recuperando {} registros OCR pendientes/interrumpidos tras reinicio", recuperados.size());
            recuperados.forEach(id -> ocrTaskExecutor.execute(() -> procesarSincrono(id)));
        }
    }

    private OcrExtractionResult ejecutarExtraccion(Path filePath, String mime) {
        if ("application/pdf".equals(mime)) {
            return pdfExtractionService.extract(filePath);
        }
        if (MIME_IMAGEN.contains(mime)) {
            return tesseractOcrEngine.recognizeImageFile(filePath);
        }
        if (MIME_OFFICE.contains(mime)) {
            return officeExtractionService.extract(filePath);
        }
        throw new BusinessRuleException("Tipo MIME no soportado por el motor de extracción OCR: " + mime);
    }

    private void validarPoliticaAntivirus(OcrStateService.OcrProcessingContext ctx) {
        EstadoAntivirus estadoAv = ctx.estadoAntivirus();
        if (estadoAv == EstadoAntivirus.INFECTADO || estadoAv == EstadoAntivirus.ERROR || estadoAv == EstadoAntivirus.PENDIENTE) {
            throw new BusinessRuleException(
                    "Procesamiento OCR bloqueado por estado antivirus del archivo: " + estadoAv.name());
        }
        if (appProperties.getAntivirus().isRequireVerified() && estadoAv != EstadoAntivirus.LIMPIO) {
            throw new BusinessRuleException(
                    "Política antivirus activa: no se ejecuta OCR sobre archivos sin verificación LIMPIO");
        }
    }

    private String sanitizeErrorMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Error interno durante el procesamiento OCR";
        }
        String basePath = fileStorageService.getRootPath().toString();
        return raw.replace(basePath, "[repositorio]");
    }
}
