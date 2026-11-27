package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class OcrExtractionUnitTest {

    @TempDir
    Path tempDir;

    private OcrHealthService healthService;
    private TesseractOcrEngine tesseractOcrEngine;
    private PdfExtractionService pdfExtractionService;
    private OfficeExtractionService officeExtractionService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getOcr().setEnabled(true);
        props.getOcr().setTessdataPath("C:/tecnofilm/tessdata");
        props.getOcr().setLanguage("spa");
        props.getOcr().setDpi(300);
        props.getOcr().setMaxPages(10);
        props.getOcr().setMaxImageDimensionPx(4500);
        props.getOcr().setMaxProcessingSeconds(60);
        props.getOcr().setMinNativeCharsPerPage(20);

        OcrResultadoRepository mockRepo = Mockito.mock(OcrResultadoRepository.class);
        healthService = new OcrHealthService(props, mockRepo);
        tesseractOcrEngine = new TesseractOcrEngine(props, healthService);
        pdfExtractionService = new PdfExtractionService(props, tesseractOcrEngine);
        officeExtractionService = new OfficeExtractionService();
    }

    @Test
    void deberiaExtraerTextoNativoDePdfDigital() throws Exception {
        Path pdfPath = tempDir.resolve("digital.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 14);
                cs.newLineAtOffset(50, 700);
                cs.showText("Tecnofilm Gestion Documental Factura Electronica 2026");
                cs.endText();
            }
            doc.save(pdfPath.toFile());
        }

        OcrExtractionResult result = pdfExtractionService.extract(pdfPath);
        assertThat(result.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(result.paginasProcesadas()).isEqualTo(1);
        assertThat(result.textoExtraido()).contains("Tecnofilm", "Factura", "2026");
    }

    @Test
    void deberiaExtraerTextoDeDocxYXlsxConApacheTika() throws Exception {
        Path docxPath = tempDir.resolve("prueba.docx");
        try (XWPFDocument docx = new XWPFDocument(); OutputStream out = Files.newOutputStream(docxPath)) {
            docx.createParagraph().createRun().setText("Contrato corporativo de empaque industrial Tecnofilm");
            docx.write(out);
        }

        OcrExtractionResult docxRes = officeExtractionService.extract(docxPath);
        assertThat(docxRes.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(docxRes.textoExtraido()).contains("Contrato corporativo", "Tecnofilm");

        Path xlsxPath = tempDir.resolve("prueba.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(xlsxPath)) {
            var sheet = wb.createSheet("Inventario");
            var row = sheet.createRow(0);
            row.createCell(0).setCellValue("Polipropileno BOPP");
            row.createCell(1).setCellValue("RUC 20123456789");
            wb.write(out);
        }

        OcrExtractionResult xlsxRes = officeExtractionService.extract(xlsxPath);
        assertThat(xlsxRes.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(xlsxRes.textoExtraido()).contains("Polipropileno BOPP", "20123456789");
    }

    @Test
    void deberiaReconocerImagenesPngJpgYPdfEscaneadoEnEspanol() throws Exception {
        Assumptions.assumeTrue(healthService.isTesseractReady(),
                "Tesseract spa.traineddata no disponible en C:/tecnofilm/tessdata");

        BufferedImage img = crearImagenTexto("FACTURA TECNOFILM CONTABILIDAD 2026");

        Path pngPath = tempDir.resolve("escaneo.png");
        ImageIO.write(img, "png", pngPath.toFile());
        OcrExtractionResult pngRes = tesseractOcrEngine.recognizeImageFile(pngPath);
        assertThat(pngRes.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(pngRes.textoExtraido().toUpperCase()).contains("TECNOFILM", "2026");

        Path jpgPath = tempDir.resolve("escaneo.jpg");
        ImageIO.write(img, "jpg", jpgPath.toFile());
        OcrExtractionResult jpgRes = tesseractOcrEngine.recognizeImageFile(jpgPath);
        assertThat(jpgRes.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(jpgRes.textoExtraido().toUpperCase()).contains("TECNOFILM", "2026");

        Path scannedPdf = tempDir.resolve("escaneado.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDImageXObject pdImage = LosslessFactory.createFromImage(doc, img);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(pdImage, 40, 500, 500, 125);
            }
            doc.save(scannedPdf.toFile());
        }

        OcrExtractionResult pdfOcr = pdfExtractionService.extract(scannedPdf);
        assertThat(pdfOcr.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(pdfOcr.textoExtraido().toUpperCase()).contains("TECNOFILM", "2026");
    }

    @Test
    void deberiaReconocerFotoBajaResolucionConSombraEInclinacion() throws Exception {
        Assumptions.assumeTrue(healthService.isTesseractReady(),
                "Tesseract spa.traineddata no disponible en C:/tecnofilm/tessdata");

        BufferedImage degraded = crearFotoFacturaBajaResolucion(760, 540);
        Path photoPath = tempDir.resolve("foto_baja_res.jpg");
        ImageIO.write(degraded, "jpg", photoPath.toFile());

        OcrExtractionResult res = tesseractOcrEngine.recognizeImageFile(photoPath);
        String upper = res.textoExtraido().toUpperCase();

        assertThat(res.metodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(res.confianzaPromedio()).isNotNull();
        assertThat(res.confianzaPromedio().doubleValue()).isGreaterThanOrEqualTo(75.0);
        assertThat(upper).contains("TECNOFILM", "20600047842");
        assertThat(upper).containsAnyOf("F001-00008899", "00008899");
    }

    @Test
    void deberiaLeerOrientacionExifYRotarImagen() {
        OcrImagePreprocessor preprocessor = new OcrImagePreprocessor();
        // Mínimo segmento JPEG APP1 Exif II (little-endian) con tag Orientation = 6 (90° CW)
        byte[] jpegExif = new byte[] {
                (byte) 0xFF, (byte) 0xD8,
                (byte) 0xFF, (byte) 0xE1, 0x00, 0x20,
                'E', 'x', 'i', 'f', 0x00, 0x00,
                'I', 'I', 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00,
                0x01, 0x00,
                0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, 0x06, 0x00, 0x00, 0x00,
                0x00, 0x00
        };

        int orientation = preprocessor.readExifOrientation(jpegExif, jpegExif.length);
        assertThat(orientation).isEqualTo(6);

        BufferedImage src = new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB);
        BufferedImage rotated = preprocessor.applyExifOrientation(src, orientation);
        assertThat(rotated.getWidth()).isEqualTo(80);
        assertThat(rotated.getHeight()).isEqualTo(120);
        rotated.flush();
        src.flush();
    }

    @Test
    void deberiaPreprocesarImagenDiminutaYSauvolaSeparableSinExcepciones() {
        OcrImagePreprocessor preprocessor = new OcrImagePreprocessor();
        BufferedImage tiny = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = tiny.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 16, 16);
            g.setColor(Color.BLACK);
            g.fillRect(4, 4, 8, 8);
        } finally {
            g.dispose();
        }

        OcrImagePreprocessor.PreprocessedCandidates candidates = preprocessor.preprocessForOcr(tiny, 4500);
        try {
            assertThat(candidates).isNotNull();
            assertThat(candidates.enhancedGray()).isNotNull();
            assertThat(candidates.adaptiveBinary()).isNotNull();
            assertThat(candidates.adaptiveBinary().getWidth()).isEqualTo(candidates.enhancedGray().getWidth());
            assertThat(candidates.adaptiveBinary().getHeight()).isEqualTo(candidates.enhancedGray().getHeight());
        } finally {
            if (candidates != null) {
                candidates.flushAll();
            }
            tiny.flush();
        }
    }

    private BufferedImage crearFotoFacturaBajaResolucion(int targetW, int targetH) {
        int hiW = 1600;
        int hiH = 1140;
        BufferedImage hiRes = new BufferedImage(hiW, hiH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = hiRes.createGraphics();
        try {
            g.setColor(new Color(235, 232, 224));
            g.fillRect(0, 0, hiW, hiH);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.rotate(Math.toRadians(2.1), hiW / 2.0, hiH / 2.0);
            g.setColor(new Color(32, 34, 38));
            g.setFont(new Font("SansSerif", Font.BOLD, 44));
            g.drawString("FACTURA ELECTRONICA F001-00008899", 110, 220);
            g.setFont(new Font("SansSerif", Font.PLAIN, 36));
            g.drawString("RAZON SOCIAL : TECNOFILM S.A.C", 110, 340);
            g.drawString("RUC : 20600047842", 110, 440);
            g.drawString("MONEDA : SOLES", 110, 540);
            g.drawString("IMPORTE TOTAL : S/ 1,475.00", 110, 640);
        } finally {
            g.dispose();
        }

        // Aplicar sombreado diagonal simulando iluminación desigual móvil y reducir resolución
        BufferedImage lowRes = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
        Graphics2D gLow = lowRes.createGraphics();
        try {
            gLow.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            gLow.drawImage(hiRes, 0, 0, targetW, targetH, null);
        } finally {
            gLow.dispose();
            hiRes.flush();
        }

        for (int y = 0; y < targetH; y++) {
            for (int x = 0; x < targetW; x++) {
                double shade = 0.52 + 0.46 * ((double) x / targetW);
                int rgb = lowRes.getRGB(x, y);
                int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * shade);
                int gr = (int) Math.min(255, ((rgb >> 8) & 0xFF) * shade);
                int b = (int) Math.min(255, (rgb & 0xFF) * shade);
                lowRes.setRGB(x, y, (r << 16) | (gr << 8) | b);
            }
        }
        return lowRes;
    }

    private BufferedImage crearImagenTexto(String texto) {
        BufferedImage img = new BufferedImage(1200, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif", Font.BOLD, 42));
            g.drawString(texto, 40, 165);
        } finally {
            g.dispose();
        }
        return img;
    }
}
