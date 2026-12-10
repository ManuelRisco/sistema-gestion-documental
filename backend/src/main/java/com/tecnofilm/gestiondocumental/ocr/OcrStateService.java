package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Gestiona transiciones de estado cortas y atómicas sobre ocr_resultados
 * para evitar transacciones largas en MariaDB durante la extracción pesada.
 */
@Service
@RequiredArgsConstructor
public class OcrStateService {

    private final OcrResultadoRepository ocrResultadoRepository;
    private final AuditService auditService;
    private final AppProperties appProperties;

    @Transactional(propagation = Propagation.REQUIRED)
    public OcrResultado crearPendienteParaVersion(Documento documento, DocumentoVersion version) {
        OcrResultado ocr = OcrResultado.builder()
                .documento(documento)
                .version(version)
                .estado(EstadoOcr.PENDIENTE)
                .metodoExtraccion(MetodoExtraccionOcr.NINGUNO)
                .idioma(appProperties.getOcr().getLanguage())
                .paginasProcesadas(0)
                .intentos(0)
                .revisadoManualmente(Boolean.FALSE)
                .build();
        return ocrResultadoRepository.save(ocr);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public OcrResultado crearCompletadoDesdeAnalisis(
            Documento documento,
            DocumentoVersion version,
            OcrExtractionResult result,
            Usuario actor
    ) {
        LocalDateTime ahora = LocalDateTime.now();
        OcrResultado ocr = OcrResultado.builder()
                .documento(documento)
                .version(version)
                .estado(EstadoOcr.COMPLETADO)
                .metodoExtraccion(result.metodoExtraccion())
                .textoExtraido(result.textoExtraido())
                .idioma(appProperties.getOcr().getLanguage())
                .paginasProcesadas(result.paginasProcesadas())
                .confianzaPromedio(result.confianzaPromedio())
                .intentos(1)
                .revisadoManualmente(Boolean.FALSE)
                .iniciadoEn(ahora)
                .completadoEn(ahora)
                .build();
        OcrResultado guardado = ocrResultadoRepository.save(ocr);

        auditService.registrarEvento(
                actor,
                actor != null ? actor.getUsername() : "ocr-analisis",
                documento,
                AuditAction.OCR_COMPLETADO,
                "OCR_RESULTADO",
                guardado.getId(),
                Map.of(
                        "documentoCodigo", documento.getCodigo(),
                        "versionId", version.getId(),
                        "metodoExtraccion", result.metodoExtraccion().name(),
                        "paginasProcesadas", result.paginasProcesadas(),
                        "reutilizadoAnalisis", true
                )
        );
        return guardado;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean intentarMarcarProcesando(Long ocrId) {
        int updated = ocrResultadoRepository.marcarComoProcesandoSiElegible(ocrId, LocalDateTime.now());
        return updated > 0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public OcrProcessingContext obtenerContextoProcesamiento(Long ocrId) {
        OcrResultado ocr = ocrResultadoRepository.findById(ocrId)
                .orElseThrow(() -> new ResourceNotFoundException("Registro OCR no encontrado: " + ocrId));
        Documento doc = ocr.getDocumento();
        DocumentoVersion version = ocr.getVersion();
        return new OcrProcessingContext(
                ocr.getId(),
                doc.getId(),
                doc.getCodigo(),
                version.getId(),
                version.getNumeroVersion(),
                version.getRutaRelativa(),
                version.getTipoMime(),
                version.getExtension(),
                version.getEstadoAntivirus()
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarInicio(OcrProcessingContext ctx) {
        auditService.registrarEventoSeguridad(
                null,
                "ocr-worker",
                ctx.documentoId(),
                AuditAction.OCR_INICIADO,
                "OCR_RESULTADO",
                ctx.ocrId(),
                Map.of(
                        "documentoCodigo", ctx.documentoCodigo(),
                        "versionId", ctx.versionId(),
                        "numeroVersion", ctx.numeroVersion()
                )
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void marcarCompletado(Long ocrId, OcrExtractionResult result) {
        OcrResultado ocr = ocrResultadoRepository.findById(ocrId)
                .orElseThrow(() -> new ResourceNotFoundException("Registro OCR no encontrado: " + ocrId));

        // Conserva textoCorregido intacto si ya hubo revisión manual previa.
        ocr.setTextoExtraido(result.textoExtraido());
        ocr.setMetodoExtraccion(result.metodoExtraccion());
        ocr.setPaginasProcesadas(result.paginasProcesadas());
        ocr.setConfianzaPromedio(result.confianzaPromedio());
        ocr.setEstado(EstadoOcr.COMPLETADO);
        ocr.setMensajeError(null);
        ocr.setCompletadoEn(LocalDateTime.now());
        ocrResultadoRepository.save(ocr);

        auditService.registrarEventoSeguridad(
                null,
                "ocr-worker",
                ocr.getDocumento().getId(),
                AuditAction.OCR_COMPLETADO,
                "OCR_RESULTADO",
                ocr.getId(),
                Map.of(
                        "documentoCodigo", ocr.getDocumento().getCodigo(),
                        "versionId", ocr.getVersion().getId(),
                        "metodoExtraccion", result.metodoExtraccion().name(),
                        "paginasProcesadas", result.paginasProcesadas(),
                        "caracteresExtraidos", result.textoExtraido() != null ? result.textoExtraido().length() : 0
                )
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void marcarError(Long ocrId, String mensajeControlado) {
        OcrResultado ocr = ocrResultadoRepository.findById(ocrId)
                .orElseThrow(() -> new ResourceNotFoundException("Registro OCR no encontrado: " + ocrId));

        String sanitized = mensajeControlado != null ? mensajeControlado.trim() : "Error desconocido durante OCR";
        if (sanitized.length() > 2000) {
            sanitized = sanitized.substring(0, 2000);
        }

        ocr.setEstado(EstadoOcr.ERROR);
        ocr.setMensajeError(sanitized);
        ocr.setCompletadoEn(LocalDateTime.now());
        ocrResultadoRepository.save(ocr);

        auditService.registrarEventoSeguridad(
                null,
                "ocr-worker",
                ocr.getDocumento().getId(),
                AuditAction.OCR_ERROR,
                "OCR_RESULTADO",
                ocr.getId(),
                Map.of(
                        "documentoCodigo", ocr.getDocumento().getCodigo(),
                        "versionId", ocr.getVersion().getId(),
                        "detalle", sanitized
                )
        );
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void prepararReproceso(OcrResultado ocr, Usuario actor) {
        if (ocr.getEstado() == EstadoOcr.PROCESANDO) {
            throw new BusinessRuleException("La versión ya se encuentra en procesamiento OCR actualmente");
        }
        ocr.setEstado(EstadoOcr.PENDIENTE);
        ocr.setMensajeError(null);
        ocrResultadoRepository.save(ocr);

        auditService.registrarEvento(
                actor,
                actor.getUsername(),
                ocr.getDocumento(),
                AuditAction.OCR_REINTENTO,
                "OCR_RESULTADO",
                ocr.getId(),
                Map.of(
                        "documentoCodigo", ocr.getDocumento().getCodigo(),
                        "versionId", ocr.getVersion().getId()
                )
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<Long> recuperarRegistrosInterrumpidos() {
        List<OcrResultado> pendientesOInterrumpidos = ocrResultadoRepository.findActivosByEstadoIn(
                List.of(EstadoOcr.PROCESANDO, EstadoOcr.PENDIENTE));
        List<Long> ids = new ArrayList<>();
        for (OcrResultado ocr : pendientesOInterrumpidos) {
            if (ocr.getEstado() == EstadoOcr.PROCESANDO) {
                ocr.setEstado(EstadoOcr.PENDIENTE);
                ocr.setMensajeError("Recuperado automáticamente tras reinicio del servidor");
                ocrResultadoRepository.save(ocr);
            }
            ids.add(ocr.getId());
        }
        return ids;
    }

    public record OcrProcessingContext(
            Long ocrId,
            Long documentoId,
            String documentoCodigo,
            Long versionId,
            Integer numeroVersion,
            String rutaRelativa,
            String tipoMime,
            String extension,
            EstadoAntivirus estadoAntivirus
    ) {
    }
}
