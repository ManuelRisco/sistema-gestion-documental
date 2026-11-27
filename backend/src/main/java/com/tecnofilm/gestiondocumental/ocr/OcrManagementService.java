package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.dto.documento.OcrResultadoResponse;
import com.tecnofilm.gestiondocumental.dto.ocr.OcrCorreccionRequest;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Expone operaciones autorizadas para consultar resultados OCR por versión,
 * solicitar reprocesamiento manual y registrar correcciones preservando el texto original.
 */
@Service
@RequiredArgsConstructor
public class OcrManagementService {

    private final DocumentoRepository documentoRepository;
    private final DocumentoVersionRepository versionRepository;
    private final OcrResultadoRepository ocrResultadoRepository;
    private final OcrStateService ocrStateService;
    private final OcrAsyncService ocrAsyncService;
    private final DocumentoAuthorizationService authorizationService;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;

    @Transactional
    public OcrResultadoResponse obtenerOcrActual(Long documentoId) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeVer(documento, actual);

        DocumentoVersion version = versionRepository.findByDocumentoIdAndEsActualTrue(documentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El documento aún no tiene una versión de archivo cargada"));

        OcrResultado ocr = ocrResultadoRepository.findByVersionId(version.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe resultado OCR para la versión actual del documento"));

        auditarConsultaOcr(actual, documento, version, ocr);
        return toResponse(ocr);
    }

    @Transactional
    public OcrResultadoResponse obtenerOcrPorVersion(Long documentoId, Long versionId) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeVer(documento, actual);

        DocumentoVersion version = versionRepository.findByIdAndDocumentoId(versionId, documentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Versión documental no encontrada para este documento"));

        OcrResultado ocr = ocrResultadoRepository.findByDocumentoIdAndVersionId(documentoId, versionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe resultado OCR para la versión indicada"));

        auditarConsultaOcr(actual, documento, version, ocr);
        return toResponse(ocr);
    }

    @Transactional
    public OcrResultadoResponse solicitarReproceso(Long documentoId, Long versionId) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeEditar(documento, actual);

        DocumentoVersion version = versionRepository.findByIdAndDocumentoId(versionId, documentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Versión documental no encontrada para este documento"));

        OcrResultado ocr = ocrResultadoRepository.findByDocumentoIdAndVersionId(documentoId, versionId)
                .orElseGet(() -> ocrStateService.crearPendienteParaVersion(documento, version));

        ocrStateService.prepararReproceso(ocr, actual);
        ocrAsyncService.programarDespuesDeCommit(ocr.getId());
        return toResponse(ocr);
    }

    @Transactional
    public OcrResultadoResponse guardarCorreccionManual(
            Long documentoId,
            Long versionId,
            OcrCorreccionRequest request
    ) {
        Documento documento = buscarDocumento(documentoId);
        Usuario actual = currentUserService.getCurrentUser();
        authorizationService.verificarPuedeEditar(documento, actual);

        versionRepository.findByIdAndDocumentoId(versionId, documentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Versión documental no encontrada para este documento"));

        OcrResultado ocr = ocrResultadoRepository.findByDocumentoIdAndVersionId(documentoId, versionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe resultado OCR para la versión indicada"));

        // Conserva textoExtraido original intacto y guarda la corrección por separado.
        ocr.setTextoCorregido(request.textoCorregido().trim());
        ocr.setRevisadoManualmente(Boolean.TRUE);
        ocr.setRevisadoPor(actual);
        ocr.setRevisadoEn(LocalDateTime.now());
        if (ocr.getEstado() == EstadoOcr.ERROR) {
            ocr.setEstado(EstadoOcr.COMPLETADO);
            ocr.setMensajeError(null);
        }

        OcrResultado guardado = ocrResultadoRepository.save(ocr);

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.OCR_CORRECCION_MANUAL,
                "OCR_RESULTADO",
                guardado.getId(),
                Map.of(
                        "documentoCodigo", documento.getCodigo(),
                        "versionId", versionId,
                        "longitudCorreccion", guardado.getTextoCorregido().length()
                )
        );

        return toResponse(guardado);
    }

    private void auditarConsultaOcr(
            Usuario actual,
            Documento documento,
            DocumentoVersion version,
            OcrResultado ocr
    ) {
        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                documento,
                AuditAction.CONSULTA_OCR,
                "OCR_RESULTADO",
                ocr.getId(),
                Map.of("codigo", documento.getCodigo(), "versionId", version.getId())
        );
    }

    private Documento buscarDocumento(Long documentoId) {
        Documento doc = documentoRepository.findByIdAndEliminadoEnIsNull(documentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Documento no encontrado con id: " + documentoId));
        if (doc.getEstado() == EstadoDocumento.ELIMINADO) {
            throw new ResourceNotFoundException("Documento no encontrado con id: " + documentoId);
        }
        return doc;
    }

    private OcrResultadoResponse toResponse(OcrResultado ocr) {
        String textoEfectivo = (ocr.getTextoCorregido() != null && !ocr.getTextoCorregido().isBlank())
                ? ocr.getTextoCorregido()
                : ocr.getTextoExtraido();

        return new OcrResultadoResponse(
                ocr.getId(),
                ocr.getDocumento().getId(),
                ocr.getVersion().getId(),
                ocr.getEstado(),
                ocr.getMetodoExtraccion(),
                ocr.getTextoExtraido(),
                ocr.getTextoCorregido(),
                textoEfectivo,
                ocr.getIdioma(),
                ocr.getPaginasProcesadas(),
                ocr.getConfianzaPromedio(),
                ocr.getMensajeError(),
                ocr.getIntentos(),
                ocr.getRevisadoManualmente(),
                ocr.getRevisadoPor() != null ? ocr.getRevisadoPor().getUsername() : null,
                ocr.getRevisadoEn(),
                ocr.getIniciadoEn(),
                ocr.getCompletadoEn()
        );
    }
}
