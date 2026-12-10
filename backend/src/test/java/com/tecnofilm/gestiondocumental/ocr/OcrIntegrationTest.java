package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.LoginRateLimiterService;
import com.tecnofilm.gestiondocumental.storage.FileStorageService;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OcrIntegrationTest {

    private static final String TEST_PWD = "OcrTest#2026!";
    private static final Path TEMP_ROOT = crearDirTemporal();

    @DynamicPropertySource
    static void configureProps(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
        registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
        registry.add("app.ocr.tessdata-path", () -> "C:/tecnofilm/tessdata");
        registry.add("app.ocr.language", () -> "spa");
        registry.add("app.ocr.recovery-enabled", () -> "false");
    }

    private static Path crearDirTemporal() {
        try {
            return Files.createTempDirectory("tecnofilm-ocr-test-");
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
    private OcrStateService ocrStateService;

    @Autowired
    private OcrAsyncService ocrAsyncService;

    @Autowired
    private FileStorageService fileStorageService;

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
    private DocumentoPermisoRepository permisoRepository;

    @Autowired
    private AuditoriaRepository auditoriaRepository;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdDocIds = new ArrayList<>();

    private String suffix;
    private Departamento deptoSis;
    private Departamento deptoCont;
    private Departamento deptoVen;
    private CategoriaDocumento catFact;

    private Usuario adminTi;
    private Usuario respCont;
    private Usuario empVen;

    @BeforeAll
    void setupFixtures() {
        suffix = String.valueOf(System.currentTimeMillis());

        deptoSis = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "SIS".equals(d.getCodigo())).findFirst().orElseThrow();
        deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "CONT".equals(d.getCodigo())).findFirst().orElseThrow();
        deptoVen = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "VEN".equals(d.getCodigo())).findFirst().orElseThrow();
        catFact = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(c -> "FACT".equals(c.getCodigo())).findFirst().orElseThrow();

        Rol rolAdmin = rolRepository.findByNombre("ADMIN_TI").orElseThrow();
        Rol rolResp = rolRepository.findByNombre("RESPONSABLE_AREA").orElseThrow();
        Rol rolEmp = rolRepository.findByNombre("EMPLEADO").orElseThrow();

        adminTi = crearUsuario("ocr.admin." + suffix, deptoSis, rolAdmin);
        respCont = crearUsuario("ocr.resp.cont." + suffix, deptoCont, rolResp);
        empVen = crearUsuario("ocr.emp.ven." + suffix, deptoVen, rolEmp);
    }

    @AfterAll
    void cleanupFixtures() {
        for (Long docId : createdDocIds) {
            permisoRepository.findAllByDocumentoIdAndActivoTrueOrderByCreadoEnDesc(docId)
                    .forEach(p -> {
                        p.setActivo(Boolean.FALSE);
                        permisoRepository.save(p);
                    });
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
    void escenarios01_05_06_07a09_extraccionAsincronaPdfNativoDocxYXlsx() throws Exception {
        AuthSession contSession = login(respCont.getUsername(), TEST_PWD);

        // 1. PDF con texto seleccionable
        byte[] pdfBytes = crearPdfNativo("Factura electronica Tecnofilm suministros industriales " + suffix);
        long pdfDocId = subirMultipart(contSession, "PDF Nativo " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "nativo.pdf", "application/pdf", pdfBytes));

        OcrResultado ocrPdf = esperarOcrTerminal(pdfDocId);
        assertThat(ocrPdf.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrPdf.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(ocrPdf.getTextoExtraido()).contains("Tecnofilm", "suministros");
        assertThat(ocrPdf.getIntentos()).isGreaterThanOrEqualTo(1);

        // 5. DOCX
        byte[] docxBytes = crearDocx("Especificacion lamina poliester Tecnofilm " + suffix);
        long docxDocId = subirMultipart(contSession, "DOCX " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "ficha.docx", "application/octet-stream", docxBytes));
        OcrResultado ocrDocx = esperarOcrTerminal(docxDocId);
        assertThat(ocrDocx.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrDocx.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.TEXTO_NATIVO);
        assertThat(ocrDocx.getTextoExtraido()).contains("lamina poliester");

        // 6. XLSX
        byte[] xlsxBytes = crearXlsx("Presupuesto contabilidad laminas " + suffix);
        long xlsxDocId = subirMultipart(contSession, "XLSX " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "cuadro.xlsx", "application/octet-stream", xlsxBytes));
        OcrResultado ocrXlsx = esperarOcrTerminal(xlsxDocId);
        assertThat(ocrXlsx.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrXlsx.getTextoExtraido()).contains("Presupuesto contabilidad");
    }

    @Test
    void escenarios02a04_ocrTesseractRealPdfEscaneadoPngYJpgEspanol() throws Exception {
        Assumptions.assumeTrue(ocrHealthService.isTesseractReady(),
                "Se omite OCR real porque spa.traineddata no está disponible");

        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);
        mockMvc.perform(get("/api/ocr/estado").session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.tesseractDisponible").value(true))
                .andExpect(jsonPath("$.idiomaConfigurado").value("spa"))
                .andExpect(jsonPath("$.idiomaDisponible").value(true));

        AuthSession contSession = login(respCont.getUsername(), TEST_PWD);

        byte[] pngBytes = crearImagenBytes("FACTURA TECNOFILM CONTABILIDAD " + suffix, "png");
        long pngDocId = subirMultipart(contSession, "Escaneo PNG " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "escaneo.png", "image/png", pngBytes));
        OcrResultado ocrPng = esperarOcrTerminal(pngDocId);
        assertThat(ocrPng.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrPng.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(ocrPng.getTextoExtraido().toUpperCase()).contains("TECNOFILM");

        byte[] jpgBytes = crearImagenBytes("BOLETA VENTA TECNOFILM " + suffix, "jpg");
        long jpgDocId = subirMultipart(contSession, "Escaneo JPG " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "escaneo.jpg", "image/jpeg", jpgBytes));
        OcrResultado ocrJpg = esperarOcrTerminal(jpgDocId);
        assertThat(ocrJpg.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrJpg.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(ocrJpg.getTextoExtraido().toUpperCase()).contains("TECNOFILM");

        byte[] scannedPdfBytes = crearPdfEscaneado("DOCUMENTO ESCANEADO TECNOFILM " + suffix);
        long scannedPdfId = subirMultipart(contSession, "PDF Escaneado " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "escaneado.pdf", "application/pdf", scannedPdfBytes));
        OcrResultado ocrScanned = esperarOcrTerminal(scannedPdfId);
        assertThat(ocrScanned.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(ocrScanned.getMetodoExtraccion()).isEqualTo(MetodoExtraccionOcr.OCR_TESSERACT);
        assertThat(ocrScanned.getTextoExtraido().toUpperCase()).contains("TECNOFILM");
    }

    @Test
    void escenarios10a13_errorReintentoRecuperacionYPrevencionDuplicados() throws Exception {
        AuthSession session = login(respCont.getUsername(), TEST_PWD);

        byte[] pdfBytes = crearPdfNativo("Documento recuperable " + suffix);
        long docId = subirMultipart(session, "Recuperacion OCR " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                null, null, null,
                new MockMultipartFile("archivo", "recup.pdf", "application/pdf", pdfBytes));

        OcrResultado inicial = esperarOcrTerminal(docId);
        DocumentoVersion version = versionRepository.findByDocumentoIdAndEsActualTrue(docId).orElseThrow();
        Path physical = fileStorageService.resolveSafePath(version.getRutaRelativa());

        // 10. Simular error cuando falta el archivo físico y reprocesar
        Files.deleteIfExists(physical);
        mockMvc.perform(post("/api/documentos/" + docId + "/versiones/" + version.getId() + "/ocr/reprocesar")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.estado").value("PENDIENTE"));

        OcrResultado conError = esperarOcrTerminal(docId);
        assertThat(conError.getEstado()).isEqualTo(EstadoOcr.ERROR);
        assertThat(conError.getMensajeError()).doesNotContain(TEMP_ROOT.toString());

        // 11. Restaurar archivo y reintentar manualmente
        Files.createDirectories(physical.getParent());
        Files.write(physical, pdfBytes);
        mockMvc.perform(post("/api/documentos/" + docId + "/versiones/" + version.getId() + "/ocr/reprocesar")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isAccepted());

        OcrResultado recuperado = esperarOcrTerminal(docId);
        assertThat(recuperado.getEstado()).isEqualTo(EstadoOcr.COMPLETADO);
        assertThat(recuperado.getIntentos()).isGreaterThan(inicial.getIntentos());

        // 12. Recuperación tras interrupción en PROCESANDO y cola PENDIENTE
        recuperado.setEstado(EstadoOcr.PROCESANDO);
        ocrResultadoRepository.save(recuperado);
        List<Long> idsRecuperados = ocrStateService.recuperarRegistrosInterrumpidos();
        assertThat(idsRecuperados).contains(recuperado.getId());
        ocrAsyncService.procesarSincrono(recuperado.getId());
        assertThat(ocrResultadoRepository.findById(recuperado.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoOcr.COMPLETADO);

        OcrResultado pendienteTrasReinicio = ocrResultadoRepository.findById(recuperado.getId()).orElseThrow();
        pendienteTrasReinicio.setEstado(EstadoOcr.PENDIENTE);
        ocrResultadoRepository.save(pendienteTrasReinicio);
        List<Long> idsPendientesRecuperados = ocrStateService.recuperarRegistrosInterrumpidos();
        assertThat(idsPendientesRecuperados).contains(pendienteTrasReinicio.getId());
        ocrAsyncService.procesarSincrono(pendienteTrasReinicio.getId());
        assertThat(ocrResultadoRepository.findById(pendienteTrasReinicio.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoOcr.COMPLETADO);

        // 13. Prevención de ejecución simultánea duplicada
        OcrResultado listo = ocrResultadoRepository.findById(recuperado.getId()).orElseThrow();
        listo.setEstado(EstadoOcr.PENDIENTE);
        ocrResultadoRepository.save(listo);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<Boolean> t1 = pool.submit(() -> {
            ready.countDown();
            start.await();
            return ocrStateService.intentarMarcarProcesando(listo.getId());
        });
        Future<Boolean> t2 = pool.submit(() -> {
            ready.countDown();
            start.await();
            return ocrStateService.intentarMarcarProcesando(listo.getId());
        });
        ready.await();
        start.countDown();
        boolean r1 = t1.get();
        boolean r2 = t2.get();
        pool.shutdown();

        assertThat(r1 ^ r2).isTrue();
    }

    @Test
    void escenarios14a20_versionesCorreccionBusquedaFulltextConfidencialidadYAuditoria() throws Exception {
        AuthSession contSession = login(respCont.getUsername(), TEST_PWD);
        AuthSession venSession = login(empVen.getUsername(), TEST_PWD);
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);

        // 14. Versión 1 y Versión 2 con textos OCR separados
        byte[] v1Pdf = crearPdfNativo("Version uno polipropileno laminado alpha " + suffix);
        long docId = subirMultipart(contSession, "Ficha Polipropileno " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                "F001-00100", "20111222333", "Proveedor Polimeros SAC",
                new MockMultipartFile("archivo", "v1.pdf", "application/pdf", v1Pdf));
        OcrResultado ocrV1 = esperarOcrTerminal(docId);

        byte[] v2Pdf = crearPdfNativo("Version dos polipropileno extruido beta " + suffix);
        MvcResult v2Res = mockMvc.perform(multipart("/api/documentos/" + docId + "/versiones")
                        .file(new MockMultipartFile("archivo", "v2.pdf", "application/pdf", v2Pdf))
                        .param("comentarioVersion", "Actualización técnica")
                        .session(contSession.httpSession())
                        .cookie(contSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", contSession.xsrfHeader()))
                .andExpect(status().isCreated())
                .andReturn();
        long v2Id = objectMapper.readTree(v2Res.getResponse().getContentAsString()).path("id").asLong();
        OcrResultado ocrV2 = esperarOcrTerminalPorVersion(v2Id);

        mockMvc.perform(get("/api/documentos/" + docId + "/versiones/" + ocrV1.getVersion().getId() + "/ocr")
                        .session(contSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.textoExtraido", containsString("alpha")));

        // 15. Corrección manual sobre v2 preservando textoExtraido original
        String correccion = "Version dos polipropileno extruido corregido F001-9988";
        mockMvc.perform(put("/api/documentos/" + docId + "/versiones/" + v2Id + "/ocr/correccion")
                        .session(contSession.httpSession())
                        .cookie(contSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", contSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"textoCorregido\":\"" + correccion + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.textoExtraido", containsString("beta")))
                .andExpect(jsonPath("$.textoCorregido").value(correccion))
                .andExpect(jsonPath("$.textoEfectivo").value(correccion))
                .andExpect(jsonPath("$.revisadoManualmente").value(true))
                .andExpect(jsonPath("$.revisadoPorUsername").value(respCont.getUsername()));

        // Segundo documento departamental y tercero CONFIDENCIAL para paginación y confidencialidad
        long doc2Id = subirMultipart(contSession, "Guia Polipropileno " + suffix, deptoCont.getId(), "DEPARTAMENTAL",
                "G001-00200", "20999888777", "Otro Proveedor SAC",
                new MockMultipartFile("archivo", "g1.pdf", "application/pdf",
                        crearPdfNativo("Guia despacho polipropileno empaque " + suffix)));
        esperarOcrTerminal(doc2Id);

        String secretoToken = "claveconfidencial" + suffix;
        long docConfId = subirMultipart(contSession, "Planilla Confidencial " + suffix, deptoCont.getId(), "CONFIDENCIAL",
                "C001-00300", "20111222333", "Proveedor Polimeros SAC",
                new MockMultipartFile("archivo", "conf.pdf", "application/pdf",
                        crearPdfNativo("Planilla " + secretoToken + " polipropileno restringido")));
        esperarOcrTerminal(docConfId);

        // 16 & 18. Búsqueda FULLTEXT + paginación
        mockMvc.perform(get("/api/documentos/buscar-contenido")
                        .param("q", "polipropileno")
                        .param("page", "0")
                        .param("size", "1")
                        .session(contSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content[0].fragmento").isNotEmpty());

        // Búsqueda sobre texto corregido
        mockMvc.perform(get("/api/documentos/buscar-contenido")
                        .param("q", "F001-9988")
                        .session(contSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].origenCoincidencia").value("TEXTO_CORREGIDO"));

        // 17. Búsqueda combinada con metadatos
        mockMvc.perform(get("/api/documentos/buscar-contenido")
                        .param("q", "polipropileno")
                        .param("departamentoId", String.valueOf(deptoCont.getId()))
                        .param("categoriaId", String.valueOf(catFact.getId()))
                        .param("rucEmisor", "20111222333")
                        .param("numeroDocumento", "F001-00100")
                        .session(contSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].documentoId").value(docId));

        // 19. Confidencialidad: ni empVen ni ADMIN_TI sin permiso ven resultados OCR del documento CONFIDENCIAL
        mockMvc.perform(get("/api/documentos/buscar-contenido")
                        .param("q", secretoToken)
                        .session(venSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());

        mockMvc.perform(get("/api/documentos/buscar-contenido")
                        .param("q", secretoToken)
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/documentos/" + docConfId + "/ocr").session(adminSession.httpSession()))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/documentos/" + docConfId + "/versiones/" + ocrV2.getVersion().getId() + "/ocr/correccion")
                        .session(venSession.httpSession())
                        .cookie(venSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", venSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"textoCorregido\":\"Intento no autorizado\"}"))
                .andExpect(status().isForbidden());

        // 20. Auditoría sin texto completo sensible en detalles
        assertThat(auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.OCR_INICIADO.name())).isNotEmpty();
        List<Auditoria> completados = auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.OCR_COMPLETADO.name());
        assertThat(completados).isNotEmpty();
        for (Auditoria a : completados) {
            if (a.getDetalles() != null) {
                assertThat(a.getDetalles()).doesNotContain(secretoToken);
            }
        }
        assertThat(auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.OCR_CORRECCION_MANUAL.name())).isNotEmpty();
    }

    @Test
    void escenario21_busquedaMetadatosCombinadosYRestriccionesRolesOcr() throws Exception {
        AuthSession contSession = login(respCont.getUsername(), TEST_PWD);
        AuthSession venSession = login(empVen.getUsername(), TEST_PWD);
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);

        // Estado global OCR permitido para RESPONSABLE_AREA y denegado para EMPLEADO
        mockMvc.perform(get("/api/ocr/estado").session(contSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idiomaConfigurado").value("spa"));
        mockMvc.perform(get("/api/ocr/estado").session(venSession.httpSession()))
                .andExpect(status().isForbidden());

        // Registrar documento PUBLICO_INTERNO, DEPARTAMENTAL y CONFIDENCIAL para probar /buscar combinado y roles OCR
        long pubId = subirMultipart(contSession, "Contrato Marco Tecnofilm " + suffix, deptoCont.getId(),
                "PUBLICO_INTERNO", "CM-001-" + suffix, "20111222333", "Proveedor Polimeros SAC",
                new MockMultipartFile("archivo", "marco.pdf", "application/pdf",
                        crearPdfNativo("Contrato marco polimeros " + suffix)));
        OcrResultado ocrPub = esperarOcrTerminal(pubId);

        long confId = subirMultipart(contSession, "Contrato Marco Confidencial " + suffix, deptoCont.getId(),
                "CONFIDENCIAL", "CM-999-" + suffix, "20111222333", "Proveedor Polimeros SAC",
                new MockMultipartFile("archivo", "conf-marco.pdf", "application/pdf",
                        crearPdfNativo("Contrato confidencial polimeros " + suffix)));
        esperarOcrTerminal(confId);

        // Búsqueda por metadatos combinados + ordenamiento + paginación para RESPONSABLE_AREA (ve ambos)
        mockMvc.perform(get("/api/documentos/buscar")
                        .param("nombre", "Contrato Marco")
                        .param("departamentoId", String.valueOf(deptoCont.getId()))
                        .param("categoriaId", String.valueOf(catFact.getId()))
                        .param("rucEmisor", "20111222333")
                        .param("proveedor", "Polimeros")
                        .param("fechaDesde", "2026-11-01")
                        .param("fechaHasta", "2026-12-31")
                        .param("page", "0")
                        .param("size", "1")
                        .param("sort", "nombre,asc")
                        .session(contSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2));

        // EMPLEADO solo ve PUBLICO_INTERNO en /buscar combinando número, RUC y proveedor; nunca el CONFIDENCIAL
        mockMvc.perform(get("/api/documentos/buscar")
                        .param("nombre", "Contrato Marco")
                        .param("rucEmisor", "20111222333")
                        .param("proveedor", "Polimeros")
                        .param("numeroDocumento", "CM-001")
                        .session(venSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(pubId));

        mockMvc.perform(get("/api/documentos/buscar")
                        .param("numeroDocumento", "CM-999-" + suffix)
                        .session(venSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // ADMIN_TI tampoco ve CONFIDENCIAL sin permiso en /buscar
        mockMvc.perform(get("/api/documentos/buscar")
                        .param("numeroDocumento", "CM-999-" + suffix)
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // EMPLEADO puede consultar OCR de PUBLICO_INTERNO, pero no reprocesar ni corregir sin permiso de edición
        mockMvc.perform(get("/api/documentos/" + pubId + "/ocr").session(venSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionId").value(ocrPub.getVersion().getId()));

        mockMvc.perform(post("/api/documentos/" + pubId + "/versiones/" + ocrPub.getVersion().getId() + "/ocr/reprocesar")
                        .session(venSession.httpSession())
                        .cookie(venSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", venSession.xsrfHeader()))
                .andExpect(status().isForbidden());
    }

    private OcrResultado esperarOcrTerminal(long docId) throws InterruptedException {
        DocumentoVersion version = versionRepository.findByDocumentoIdAndEsActualTrue(docId).orElseThrow();
        return esperarOcrTerminalPorVersion(version.getId());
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

    private long subirMultipart(
            AuthSession session,
            String nombre,
            Long deptoId,
            String nivel,
            String numDoc,
            String ruc,
            String proveedor,
            MockMultipartFile archivo
    ) throws Exception {
        String json = """
                {
                  "nombre": "%s",
                  "categoriaId": %d,
                  "departamentoId": %d,
                  "fechaDocumento": "2026-11-26",
                  "numeroDocumento": %s,
                  "rucEmisor": %s,
                  "proveedor": %s,
                  "nivelConfidencialidad": "%s",
                  "origenRegistro": "NUEVO_DOCUMENTO"
                }
                """.formatted(
                nombre,
                catFact.getId(),
                deptoId,
                numDoc != null ? "\"" + numDoc + "\"" : "null",
                ruc != null ? "\"" + ruc + "\"" : "null",
                proveedor != null ? "\"" + proveedor + "\"" : "null",
                nivel
        );
        MockMultipartFile meta = new MockMultipartFile("metadata", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8));

        MvcResult result = mockMvc.perform(multipart("/api/documentos")
                        .file(meta)
                        .file(archivo)
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
        createdDocIds.add(id);
        return id;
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
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new AuthSession(session, active, active.getValue(), body);
    }

    private Usuario crearUsuario(String username, Departamento depto, Rol rol) {
        Usuario u = usuarioRepository.save(Usuario.builder()
                .username(username)
                .email(username + "@tecnofilm.local")
                .passwordHash(passwordEncoder.encode(TEST_PWD))
                .nombres("Usuario")
                .apellidos("OCR")
                .departamento(depto)
                .roles(Set.of(rol))
                .puedeSubirDocumentos(true)
                .activo(true)
                .requiereCambioPassword(false)
                .build());
        createdUserIds.add(u.getId());
        return u;
    }

    private byte[] crearPdfNativo(String texto) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(40, 700);
                cs.showText(texto);
                cs.endText();
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    private byte[] crearPdfEscaneado(String texto) throws IOException {
        BufferedImage img = crearImagen(texto);
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDImageXObject pdImage = LosslessFactory.createFromImage(doc, img);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(pdImage, 40, 500, 500, 125);
            }
            doc.save(baos);
            return baos.toByteArray();
        } finally {
            img.flush();
        }
    }

    private byte[] crearImagenBytes(String texto, String format) throws IOException {
        BufferedImage img = crearImagen(texto);
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(img, format, baos);
            return baos.toByteArray();
        } finally {
            img.flush();
        }
    }

    private BufferedImage crearImagen(String texto) {
        BufferedImage img = new BufferedImage(1200, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif", Font.BOLD, 38));
            g.drawString(texto, 35, 165);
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

    private byte[] crearXlsx(String texto) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            wb.createSheet("Datos").createRow(0).createCell(0).setCellValue(texto);
            wb.write(baos);
            return baos.toByteArray();
        }
    }

    private record AuthSession(
            MockHttpSession httpSession,
            Cookie xsrfCookie,
            String xsrfHeader,
            JsonNode loginBody
    ) {
    }
}
