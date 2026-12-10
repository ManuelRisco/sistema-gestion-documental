package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.OcrAnalisisPreliminar;
import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.OcrAnalisisPreliminarRepository;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.LoginRateLimiterService;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentoAnalisisIntegrationTest {

    private static final String TEST_PWD = "Analisis#2026!";
    private static final Path TEMP_ROOT = crearDirTemporal();

    @DynamicPropertySource
    static void configureProps(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
        registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
        registry.add("app.storage.temp-analysis-path", () -> TEMP_ROOT.resolve("tmp-analisis").toString());
        registry.add("app.ocr.tessdata-path", () -> "C:/tecnofilm/tessdata");
        registry.add("app.ocr.language", () -> "spa");
        registry.add("app.ocr.recovery-enabled", () -> "false");
    }

    private static Path crearDirTemporal() {
        try {
            return Files.createTempDirectory("tecnofilm-analisis-test-");
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private LoginRateLimiterService rateLimiterService;

    @Autowired
    private OcrHealthService ocrHealthService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private CategoriaDocumentoRepository categoriaRepository;

    @Autowired
    private RolRepository rolRepository;

    @Autowired
    private DocumentoRepository documentoRepository;

    @Autowired
    private DocumentoVersionRepository versionRepository;

    @Autowired
    private OcrResultadoRepository ocrResultadoRepository;

    @Autowired
    private OcrAnalisisPreliminarRepository ocrAnalisisPreliminarRepository;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdDocIds = new ArrayList<>();

    private String suffix;
    private Departamento deptoCont;
    private CategoriaDocumento catFact;
    private Usuario respCont;
    private Usuario empSinPermiso;

    @BeforeAll
    void setupFixtures() {
        suffix = String.valueOf(System.currentTimeMillis());

        deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "CONT".equals(d.getCodigo())).findFirst().orElseThrow();
        catFact = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(c -> "FACT".equals(c.getCodigo())).findFirst().orElseThrow();

        Rol rolResp = rolRepository.findByNombre("RESPONSABLE_AREA").orElseThrow();
        Rol rolEmp = rolRepository.findByNombre("EMPLEADO").orElseThrow();

        respCont = crearUsuario("analis.resp." + suffix, deptoCont, rolResp, true);
        empSinPermiso = crearUsuario("analis.emp." + suffix, deptoCont, rolEmp, false);
    }

    @AfterAll
    void cleanupFixtures() {
        for (Long docId : createdDocIds) {
            documentoRepository.findById(docId).ifPresent(doc -> {
                doc.setEstado(EstadoDocumento.ELIMINADO);
                doc.setEliminadoEn(LocalDateTime.now());
                documentoRepository.save(doc);
            });
        }
        for (Long userId : createdUserIds) {
            usuarioRepository.findById(userId).ifPresent(u -> {
                u.setActivo(Boolean.FALSE);
                u.setEliminadoEn(LocalDateTime.now());
                usuarioRepository.save(u);
            });
        }
        try (var walk = Files.walk(TEMP_ROOT)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    @BeforeEach
    void resetLimiter() {
        rateLimiterService.clearAll();
    }

    @Test
    void deberiaAnalizarPdfNativoSinCrearDocumentoYReutilizarPorAnalysisIdYHash() throws Exception {
        AuthSession session = login(respCont.getUsername(), TEST_PWD);

        long docsAntes = documentoRepository.count();
        byte[] facturaPdf = crearPdfNativoMultilinea(List.of(
                "POLIMEROS DEL SUR S.A.C.",
                "RUC: 20601234565",
                "FACTURA ELECTRONICA",
                "F001-00004567",
                "Fecha de Emision: 26/11/2026",
                "Senor(es): TECNOFILM S.A.C.",
                "RUC: 20123456786",
                "Moneda: SOLES",
                "Op. Gravada: S/ 1000.00",
                "IGV (18%): S/ 180.00",
                "Importe Total: S/ 1180.00"
        ));

        MockMultipartFile archivoAnalisis = new MockMultipartFile(
                "archivo", "factura-f001.pdf", "application/pdf", facturaPdf);

        MvcResult resAnalisis = mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(archivoAnalisis)
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysisId").isNotEmpty())
                .andExpect(jsonPath("$.sha256").isNotEmpty())
                .andExpect(jsonPath("$.metodoExtraccion").value("TEXTO_NATIVO"))
                .andExpect(jsonPath("$.tipoDocumentoDetectado").value("FACTURA_ELECTRONICA"))
                .andExpect(jsonPath("$.categoriaSugeridaCodigo").value("FACT"))
                .andExpect(jsonPath("$.rucEmisor").value("20601234565"))
                .andExpect(jsonPath("$.rucEmisorValido").value(true))
                .andExpect(jsonPath("$.razonSocialEmisor").value("POLIMEROS DEL SUR S.A.C."))
                .andExpect(jsonPath("$.serie").value("F001"))
                .andExpect(jsonPath("$.correlativo").value("00004567"))
                .andExpect(jsonPath("$.numeroDocumento").value("F001-00004567"))
                .andExpect(jsonPath("$.fechaEmision").value("2026-11-26"))
                .andExpect(jsonPath("$.moneda").value("PEN"))
                .andExpect(jsonPath("$.baseImponible").value(1000.0))
                .andExpect(jsonPath("$.igv").value(180.0))
                .andExpect(jsonPath("$.importeTotal").value(1180.0))
                .andReturn();

        // Análisis preliminar no crea filas en documentos ni deja archivos temporales sueltos
        assertThat(documentoRepository.count()).isEqualTo(docsAntes);
        assertTempDirEmpty();

        JsonNode analysisJson = objectMapper.readTree(resAnalisis.getResponse().getContentAsString());
        String analysisId = analysisJson.path("analysisId").asString();

        // El escaneo preliminar queda persistido en MariaDB (no solo en RAM)
        OcrAnalisisPreliminar analisisPersistido = ocrAnalisisPreliminarRepository.findByAnalysisId(analysisId)
                .orElseThrow();
        assertThat(analisisPersistido.getConsumido()).isFalse();
        assertThat(analisisPersistido.getTextoExtraido()).contains("F001-00004567");

        // Re-analizar el mismo archivo reutiliza el registro persistido en BD sin duplicarlo
        MvcResult resAnalisisRepetido = mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "factura-f001.pdf", "application/pdf", facturaPdf))
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isOk())
                .andReturn();
        String analysisIdRepetido = objectMapper.readTree(resAnalisisRepetido.getResponse().getContentAsString())
                .path("analysisId").asString();
        assertThat(analysisIdRepetido).isEqualTo(analysisId);

        // Registrar usando el mismo archivo y analysisId -> reutiliza OCR sin re-ejecutar en cola
        long docReutilizado = subirConAnalysisId(session, "Factura Reutilizada " + suffix, facturaPdf, analysisId);
        var verReutilizada = versionRepository.findByDocumentoIdAndEsActualTrue(docReutilizado).orElseThrow();
        OcrResultado ocrReutilizado = ocrResultadoRepository.findByVersionId(verReutilizada.getId()).orElseThrow();
        assertThat(ocrReutilizado.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrReutilizado.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(ocrReutilizado.getTextoExtraido()).contains("F001-00004567");

        OcrAnalisisPreliminar analisisConsumido = ocrAnalisisPreliminarRepository.findByAnalysisId(analysisId)
                .orElseThrow();
        assertThat(analisisConsumido.getConsumido()).isTrue();
        assertThat(analisisConsumido.getConsumidoEn()).isNotNull();
        assertThat(analisisConsumido.getDocumento()).isNotNull();
        assertThat(analisisConsumido.getDocumento().getId()).isEqualTo(docReutilizado);

        // Mismo analysisId pero archivo distinto (otro hash) -> NO reutiliza resultado anterior
        byte[] otroPdf = crearPdfNativoMultilinea(List.of(
                "OTRA EMPRESA S.A.C.",
                "Contenido exclusivo archivo diferente " + suffix
        ));
        long docDiferente = subirConAnalysisId(session, "Archivo Diferente " + suffix, otroPdf, analysisId);
        var verDif = versionRepository.findByDocumentoIdAndEsActualTrue(docDiferente).orElseThrow();
        OcrResultado ocrDif = esperarOcrTerminalPorVersion(verDif.getId());
        assertThat(ocrDif.getTextoExtraido()).contains("Contenido exclusivo archivo diferente");
        assertThat(ocrDif.getTextoExtraido()).doesNotContain("F001-00004567");
    }

    @Test
    void deberiaReutilizarAnalisisPersistidoEnBdSinAnalysisId() throws Exception {
        AuthSession session = login(respCont.getUsername(), TEST_PWD);

        byte[] facturaPdf = crearPdfNativoMultilinea(List.of(
                "INDUSTRIAS PACIFICO S.A.C.",
                "RUC: 20601234565",
                "FACTURA ELECTRONICA",
                "F002-00009999",
                "Persistencia sin id " + suffix
        ));

        MvcResult resAnalisis = mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "factura-f002.pdf", "application/pdf", facturaPdf))
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isOk())
                .andReturn();

        String analysisId = objectMapper.readTree(resAnalisis.getResponse().getContentAsString())
                .path("analysisId").asString();
        assertThat(ocrAnalisisPreliminarRepository.findByAnalysisId(analysisId)).isPresent();

        // Registrar el mismo archivo sin enviar analysisId (p.ej., tras reinicio de navegador/servidor)
        long docId = subirConAnalysisId(session, "Factura Sin AnalysisId " + suffix, facturaPdf, null);
        var ver = versionRepository.findByDocumentoIdAndEsActualTrue(docId).orElseThrow();
        OcrResultado ocr = ocrResultadoRepository.findByVersionId(ver.getId()).orElseThrow();
        assertThat(ocr.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocr.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(ocr.getTextoExtraido()).contains("F002-00009999");

        OcrAnalisisPreliminar consumido = ocrAnalisisPreliminarRepository.findByAnalysisId(analysisId).orElseThrow();
        assertThat(consumido.getConsumido()).isTrue();
        assertThat(consumido.getConsumidoEn()).isNotNull();
        assertThat(consumido.getDocumento()).isNotNull();
        assertThat(consumido.getDocumento().getId()).isEqualTo(docId);
    }

    @Test
    void deberiaAnalizarFacturaPdfEscaneadaEImagenConTesseractOcr() throws Exception {
        Assumptions.assumeTrue(ocrHealthService.isTesseractReady(),
                "Se omite OCR de factura escaneada porque spa.traineddata no está disponible");

        AuthSession session = login(respCont.getUsername(), TEST_PWD);

        List<String> lineasFactura = List.of(
                "DISTRIBUIDORA ANDINA SAC",
                "RUC: 20601234565",
                "FACTURA ELECTRONICA",
                "F001-00008812",
                "FECHA DE EMISION: 26/11/2026",
                "OP. GRAVADA: 500.00",
                "IGV: 90.00",
                "IMPORTE TOTAL: 590.00"
        );

        byte[] imgBytes = crearImagenFacturaBytes(lineasFactura, "png");
        mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "foto-factura.png", "image/png", imgBytes))
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metodoExtraccion").value("OCR_TESSERACT"))
                .andExpect(jsonPath("$.rucEmisor").value("20601234565"))
                .andExpect(jsonPath("$.numeroDocumento").value("F001-00008812"));

        byte[] scannedPdf = crearPdfEscaneadoFactura(lineasFactura);
        mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "escaneo-factura.pdf", "application/pdf", scannedPdf))
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metodoExtraccion").value("OCR_TESSERACT"))
                .andExpect(jsonPath("$.rucEmisor").value("20601234565"));

        assertTempDirEmpty();
    }

    @Test
    void deberiaAplicarSeguridadAutorizacionCsrfYValidacionArchivoEnAnalisis() throws Exception {
        AuthSession empSession = login(empSinPermiso.getUsername(), TEST_PWD);
        AuthSession respSession = login(respCont.getUsername(), TEST_PWD);

        byte[] pdf = crearPdfNativoMultilinea(List.of("Factura", "F001-0001"));

        // Empleado sin permiso de carga recibe 403
        mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "f.pdf", "application/pdf", pdf))
                        .session(empSession.httpSession())
                        .cookie(empSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", empSession.xsrfHeader()))
                .andExpect(status().isForbidden());

        // Sin token CSRF recibe 403
        mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "f.pdf", "application/pdf", pdf))
                        .session(respSession.httpSession()))
                .andExpect(status().isForbidden());

        // HTML peligroso disfrazado de PDF recibe 400
        mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "falso.pdf", "application/pdf",
                                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)))
                        .session(respSession.httpSession())
                        .cookie(respSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                .andExpect(status().isBadRequest());

        // DOCX válido rechazado por /analizar (solo PDF e imágenes)
        byte[] docx = crearDocx("Documento Word " + suffix);
        mockMvc.perform(multipart("/api/documentos/analizar")
                        .file(new MockMultipartFile("archivo", "memo.docx", "application/octet-stream", docx))
                        .session(respSession.httpSession())
                        .cookie(respSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                .andExpect(status().isBadRequest());

        assertTempDirEmpty();
    }

    private long subirConAnalysisId(AuthSession session, String nombre, byte[] pdfBytes, String analysisId) throws Exception {
        String json = """
                {
                  "nombre": "%s",
                  "categoriaId": %d,
                  "departamentoId": %d,
                  "fechaDocumento": "2026-11-26",
                  "nivelConfidencialidad": "DEPARTAMENTAL"
                }
                """.formatted(nombre, catFact.getId(), deptoCont.getId());

        var requestBuilder = multipart("/api/documentos")
                .file(new MockMultipartFile("metadata", "", MediaType.APPLICATION_JSON_VALUE,
                        json.getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("archivo", "factura.pdf", "application/pdf", pdfBytes))
                .session(session.httpSession())
                .cookie(session.xsrfCookie())
                .header("X-XSRF-TOKEN", session.xsrfHeader());
        if (analysisId != null) {
            requestBuilder.param("analysisId", analysisId);
        }

        MvcResult result = mockMvc.perform(requestBuilder)
                .andExpect(status().isCreated())
                .andReturn();

        long id = objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
        createdDocIds.add(id);
        return id;
    }

    private OcrResultado esperarOcrTerminalPorVersion(long versionId) throws InterruptedException {
        Instant timeout = Instant.now().plus(Duration.ofSeconds(15));
        while (Instant.now().isBefore(timeout)) {
            OcrResultado ocr = ocrResultadoRepository.findByVersionId(versionId).orElse(null);
            if (ocr != null && (ocr.getEstado() == EstadoOcr.COMPLETADO || ocr.getEstado() == EstadoOcr.ERROR)) {
                return ocr;
            }
            Thread.sleep(150);
        }
        return ocrResultadoRepository.findByVersionId(versionId).orElseThrow();
    }

    private void assertTempDirEmpty() throws IOException {
        Path tempDir = TEMP_ROOT.resolve("tmp-analisis");
        if (!Files.exists(tempDir)) {
            return;
        }
        try (Stream<Path> s = Files.list(tempDir)) {
            assertThat(s.count()).isZero();
        }
    }

    private AuthSession login(String username, String password) throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult csrfRes = mockMvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk())
                .andReturn();
        Cookie xsrfCookie = csrfRes.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrfCookie).isNotNull();

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .session(session)
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie updated = result.getResponse().getCookie("XSRF-TOKEN");
        Cookie active = updated != null ? updated : xsrfCookie;
        return new AuthSession(session, active, active.getValue());
    }

    private Usuario crearUsuario(String username, Departamento depto, Rol rol, boolean puedeSubir) {
        Usuario u = usuarioRepository.save(Usuario.builder()
                .username(username)
                .email(username + "@tecnofilm.local")
                .passwordHash(passwordEncoder.encode(TEST_PWD))
                .nombres("Usuario")
                .apellidos("Analisis")
                .departamento(depto)
                .roles(Set.of(rol))
                .puedeSubirDocumentos(puedeSubir)
                .activo(true)
                .requiereCambioPassword(false)
                .build());
        createdUserIds.add(u.getId());
        return u;
    }

    private byte[] crearPdfNativoMultilinea(List<String> lines) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(16f);
                cs.newLineAtOffset(40, 740);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private byte[] crearPdfEscaneadoFactura(List<String> lines) throws IOException {
        BufferedImage img = crearImagenFactura(lines);
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDImageXObject pdImage = LosslessFactory.createFromImage(doc, img);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(pdImage, 30, 300, 520, 380);
            }
            doc.save(baos);
            return baos.toByteArray();
        } finally {
            img.flush();
        }
    }

    private byte[] crearImagenFacturaBytes(List<String> lines, String format) throws IOException {
        BufferedImage img = crearImagenFactura(lines);
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(img, format, baos);
            return baos.toByteArray();
        } finally {
            img.flush();
        }
    }

    private BufferedImage crearImagenFactura(List<String> lines) {
        BufferedImage img = new BufferedImage(1300, 750, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif", Font.BOLD, 34));
            int y = 90;
            for (String line : lines) {
                g.drawString(line, 50, y);
                y += 72;
            }
        } finally {
            g.dispose();
        }
        return img;
    }

    private byte[] crearDocx(String texto) throws IOException {
        try (XWPFDocument docx = new XWPFDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            docx.createParagraph().createRun().setText(texto);
            docx.write(baos);
            return baos.toByteArray();
        }
    }

    private record AuthSession(MockHttpSession httpSession, Cookie xsrfCookie, String xsrfHeader) {
    }
}
