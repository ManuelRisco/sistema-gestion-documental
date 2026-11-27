package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.Instant;

/**
 * Estrategia híbrida inteligente para PDF:
 * 1. Extrae texto nativo seleccionable página por página con PDFBox 3.x.
 * 2. Solo en páginas sin texto suficiente renderiza la página a imagen (300 DPI)
 *    y aplica Tesseract OCR liberando inmediatamente el buffer de memoria.
 */
@Service
@RequiredArgsConstructor
public class PdfExtractionService {

    private final AppProperties appProperties;
    private final TesseractOcrEngine tesseractOcrEngine;

    public OcrExtractionResult extract(Path pdfPath) {
        AppProperties.Ocr cfg = appProperties.getOcr();
        Instant deadline = Instant.now().plusSeconds(Math.max(5, cfg.getMaxProcessingSeconds()));

        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            int totalPages = document.getNumberOfPages();
            if (totalPages <= 0) {
                return new OcrExtractionResult("", MetodoExtraccionOcr.NINGUNO, 0, null);
            }

            int pagesToProcess = Math.min(totalPages, Math.max(1, cfg.getMaxPages()));
            PDFTextStripper stripper = new PDFTextStripper();
            PDFRenderer renderer = null;

            StringBuilder fullText = new StringBuilder();
            int nativePages = 0;
            int ocrPages = 0;
            double sumConfidence = 0;
            int confidencePages = 0;

            for (int pageNumber = 1; pageNumber <= pagesToProcess; pageNumber++) {
                if (Instant.now().isAfter(deadline)) {
                    throw new BusinessRuleException(
                            "Tiempo máximo de procesamiento OCR excedido en la página " + pageNumber);
                }

                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String nativeText = normalizeText(stripper.getText(document));

                if (nativeText.length() >= cfg.getMinNativeCharsPerPage()) {
                    appendPageText(fullText, nativeText);
                    nativePages++;
                } else {
                    if (renderer == null) {
                        renderer = new PDFRenderer(document);
                    }
                    float effectiveDpi = calcularDpiSeguro(document.getPage(pageNumber - 1), cfg);
                    BufferedImage pageImage = renderer.renderImageWithDPI(pageNumber - 1, effectiveDpi, ImageType.RGB);
                    try {
                        TesseractOcrEngine.PageOcrOutput ocrOutput = tesseractOcrEngine.recognizeBufferedImage(pageImage);
                        String chosen = !ocrOutput.text().isBlank() ? ocrOutput.text() : nativeText;
                        appendPageText(fullText, chosen);
                        if (!ocrOutput.text().isBlank()) {
                            ocrPages++;
                            if (ocrOutput.confidence() != null) {
                                sumConfidence += ocrOutput.confidence();
                                confidencePages++;
                            }
                        } else if (!nativeText.isBlank()) {
                            nativePages++;
                        }
                    } finally {
                        pageImage.flush();
                    }
                }
            }

            MetodoExtraccionOcr metodo;
            if (nativePages > 0 && ocrPages > 0) {
                metodo = MetodoExtraccionOcr.MIXTO;
            } else if (ocrPages > 0) {
                metodo = MetodoExtraccionOcr.OCR_TESSERACT;
            } else if (nativePages > 0 || !fullText.isEmpty()) {
                metodo = MetodoExtraccionOcr.TEXTO_NATIVO;
            } else {
                metodo = MetodoExtraccionOcr.NINGUNO;
            }

            BigDecimal avgConfidence = confidencePages > 0
                    ? BigDecimal.valueOf(sumConfidence / confidencePages).setScale(2, RoundingMode.HALF_UP)
                    : null;

            return new OcrExtractionResult(fullText.toString().trim(), metodo, pagesToProcess, avgConfidence);
        } catch (BusinessRuleException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new StorageException("No se pudo leer el archivo PDF durante la extracción OCR", ex);
        }
    }

    private float calcularDpiSeguro(PDPage page, AppProperties.Ocr cfg) {
        float targetDpi = Math.max(72, cfg.getDpi());
        int maxDim = cfg.getMaxImageDimensionPx();
        if (maxDim <= 0) {
            return targetDpi;
        }
        PDRectangle mediaBox = page.getMediaBox();
        double widthInches = mediaBox.getWidth() / 72.0;
        double heightInches = mediaBox.getHeight() / 72.0;
        double maxInches = Math.max(widthInches, heightInches);
        if (maxInches <= 0) {
            return targetDpi;
        }
        double maxAllowedDpi = maxDim / maxInches;
        return (float) Math.max(72.0, Math.min(targetDpi, maxAllowedDpi));
    }

    private void appendPageText(StringBuilder builder, String pageText) {
        if (pageText == null || pageText.isBlank()) {
            return;
        }
        if (!builder.isEmpty()) {
            builder.append("\n\n");
        }
        builder.append(pageText);
    }

    private String normalizeText(String raw) {
        return raw != null ? raw.replaceAll("[ \\t]+", " ").trim() : "";
    }
}
