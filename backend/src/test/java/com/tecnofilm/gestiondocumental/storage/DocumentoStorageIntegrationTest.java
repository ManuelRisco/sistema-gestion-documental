package com.tecnofilm.gestiondocumental.storage;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoVersionResponse;
import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import com.tecnofilm.gestiondocumental.security.LoginRateLimiterService;
import com.tecnofilm.gestiondocumental.service.DocumentoVersionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentoStorageIntegrationTest {

        private static final String TEST_PWD = "Almacen#2026!";
        private static final Path TEMP_ROOT = crearDirTemporal();

        @DynamicPropertySource
        static void configureTempStorage(DynamicPropertyRegistry registry) {
                registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
                registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
                registry.add("app.storage.max-file-size-mb", () -> "1");
                registry.add("app.ocr.auto-trigger-on-upload", () -> "false");
        }

        private static Path crearDirTemporal() {
                try {
                        return Files.createTempDirectory("tecnofilm-storage-test-");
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
        private AppProperties appProperties;

        @Autowired
        private Sha256Service sha256Service;

        @Autowired
        private FileStorageService fileStorageService;

        @Autowired
        private DocumentoVersionService documentoVersionService;

        @Autowired
        private TransactionTemplate transactionTemplate;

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
        private DocumentoPermisoRepository permisoRepository;

        @Autowired
        private AuditoriaRepository auditoriaRepository;

        private final List<Long> createdUserIds = new ArrayList<>();
        private final List<Long> createdDocIds = new ArrayList<>();

        private String suffix;
        private Departamento deptoCont;
        private Departamento deptoVen;
        private CategoriaDocumento catFact;

        private Usuario respCont;
        private Usuario empVen;

        @BeforeAll
        void setupFixtures() {
                suffix = String.valueOf(System.currentTimeMillis());

                deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                                .filter(d -> "CONT".equals(d.getCodigo())).findFirst().orElseThrow();
                deptoVen = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                                .filter(d -> "VEN".equals(d.getCodigo())).findFirst().orElseThrow();
                catFact = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                                .filter(c -> "FACT".equals(c.getCodigo())).findFirst().orElseThrow();

                Rol rolResp = rolRepository.findByNombre("RESPONSABLE_AREA").orElseThrow();
                Rol rolEmp = rolRepository.findByNombre("EMPLEADO").orElseThrow();

                respCont = crearUsuario("stg.resp.cont." + suffix, deptoCont, rolResp);
                empVen = crearUsuario("stg.emp.ven." + suffix, deptoVen, rolEmp);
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
        void escenarios01a03y08_subidaPdfImagenYDocxValidosConSha256() throws Exception {
                AuthSession session = login(respCont.getUsername(), TEST_PWD);

                // 1. PDF válido
                byte[] pdfBytes = crearPdfBytes("PDF-E5-01-" + suffix);
                String expectedSha = sha256Hex(pdfBytes);
                MockMultipartFile pdfFile = new MockMultipartFile(
                                "archivo", "factura-001.pdf", "application/octet-stream", pdfBytes);

                long pdfDocId = subirDocumentoMultipart(session, "Factura PDF " + suffix, "DEPARTAMENTAL", pdfFile,
                                false);
                DocumentoVersion vPdf = versionRepository.findByDocumentoIdAndEsActualTrue(pdfDocId).orElseThrow();
                assertThat(sha256Service.calculate(fileStorageService.resolveSafePath(vPdf.getRutaRelativa())))
                                .isEqualTo(expectedSha);
                assertThat(vPdf.getSha256()).isEqualTo(expectedSha);
                assertThat(vPdf.getTipoMime()).isEqualTo("application/pdf");
                assertThat(vPdf.getNombreOriginal()).isEqualTo("factura-001.pdf");
                assertThat(vPdf.getRutaRelativa()).matches("^\\d{4}/\\d{2}/[0-9a-f-]+\\.pdf$");

                // 2. Imagen PNG válida
                byte[] pngBytes = crearPngBytes(suffix + "-png");
                MockMultipartFile pngFile = new MockMultipartFile("archivo", "escaneo.png", "image/png", pngBytes);
                long pngDocId = subirDocumentoMultipart(session, "Boleta PNG " + suffix, "DEPARTAMENTAL", pngFile,
                                false);
                DocumentoVersion vPng = versionRepository.findByDocumentoIdAndEsActualTrue(pngDocId).orElseThrow();
                assertThat(vPng.getTipoMime()).isEqualTo("image/png");

                // 3. DOCX válido
                byte[] docxBytes = crearDocxValido("Contenido DOCX " + suffix);
                MockMultipartFile docxFile = new MockMultipartFile(
                                "archivo", "informe.docx", "application/octet-stream", docxBytes);
                long docxDocId = subirDocumentoMultipart(session, "Informe DOCX " + suffix, "DEPARTAMENTAL", docxFile,
                                false);
                DocumentoVersion vDocx = versionRepository.findByDocumentoIdAndEsActualTrue(docxDocId).orElseThrow();
                assertThat(vDocx.getTipoMime())
                                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        }

        @Test
        void escenarios04a07_rechazoExtensionMimeManipuladoArchivoVacioYExcesoTamano() throws Exception {
                AuthSession session = login(respCont.getUsername(), TEST_PWD);
                MockMultipartFile meta = metadataPart("Archivo Inválido", "DEPARTAMENTAL");

                // 4. Extensión no permitida (.html)
                MockMultipartFile htmlFile = new MockMultipartFile(
                                "archivo", "pagina.html", "text/html",
                                "<html><body>XSS</body></html>".getBytes(StandardCharsets.UTF_8));
                mockMvc.perform(multipart("/api/documentos")
                                .file(meta)
                                .file(htmlFile)
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isBadRequest());

                // 5. MIME manipulado (ejecutable MZ renombrado a .pdf y PNG renombrado a .pdf)
                MockMultipartFile exeAsPdf = new MockMultipartFile(
                                "archivo", "troyano.pdf", "application/pdf",
                                new byte[] { 0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00 });
                mockMvc.perform(multipart("/api/documentos")
                                .file(meta)
                                .file(exeAsPdf)
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message", containsString("application/x-msdownload")));

                MockMultipartFile pngAsPdf = new MockMultipartFile(
                                "archivo", "falso.pdf", "application/pdf", crearPngBytes("FAKE-PDF-" + suffix));
                mockMvc.perform(multipart("/api/documentos")
                                .file(meta)
                                .file(pngAsPdf)
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message", containsString("PDF válido")));

                // 6. Archivo vacío
                MockMultipartFile emptyFile = new MockMultipartFile("archivo", "vacio.pdf", "application/pdf",
                                new byte[0]);
                mockMvc.perform(multipart("/api/documentos")
                                .file(meta)
                                .file(emptyFile)
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isBadRequest());

                // 7. Archivo que excede el límite (maxFileSizeMb = 1 MB)
                byte[] oversize = new byte[1024 * 1024 + 512];
                System.arraycopy("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII), 0, oversize, 0, 9);
                MockMultipartFile bigPdf = new MockMultipartFile("archivo", "grande.pdf", "application/pdf", oversize);
                mockMvc.perform(multipart("/api/documentos")
                                .file(meta)
                                .file(bigPdf)
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message", containsString("tamaño máximo")));
        }

        @Test
        void escenarios09y10_deteccionYConfirmacionDeDuplicadosSinSobrescribir() throws Exception {
                AuthSession contSession = login(respCont.getUsername(), TEST_PWD);
                AuthSession venSession = login(empVen.getUsername(), TEST_PWD);

                byte[] pdfDuplicado = crearPdfBytes("DUPLICADO-" + suffix);
                String expectedSha = sha256Hex(pdfDuplicado);
                MockMultipartFile file1 = new MockMultipartFile("archivo", "original.pdf", "application/pdf",
                                pdfDuplicado);
                long doc1Id = subirDocumentoMultipart(contSession, "Original Confidencial " + suffix, "CONFIDENCIAL",
                                file1, false);
                Documento doc1 = documentoRepository.findById(doc1Id).orElseThrow();
                DocumentoVersion v1 = versionRepository.findByDocumentoIdAndEsActualTrue(doc1Id).orElseThrow();

                // 9. Ventas sube el mismo archivo: recibe advertencia 409 SIN ver el código del
                // confidencial ajeno
                MockMultipartFile fileDup = new MockMultipartFile("archivo", "copia.pdf", "application/pdf",
                                pdfDuplicado);
                mockMvc.perform(multipart("/api/documentos")
                                .file(metadataPart("Copia Ventas", "DEPARTAMENTAL"))
                                .file(fileDup)
                                .session(venSession.httpSession())
                                .cookie(venSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", venSession.xsrfHeader()))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.duplicadoDetectado").value(true))
                                .andExpect(jsonPath("$.sha256").value(expectedSha))
                                .andExpect(jsonPath("$.cantidadCoincidencias").value(1))
                                .andExpect(jsonPath("$.documentosCoincidentesVisibles").isEmpty());

                // 10. Confirmación explícita permite crear copia independiente sin sobrescribir
                // la original
                long doc2Id = subirDocumentoMultipart(venSession, "Copia Confirmada " + suffix, "DEPARTAMENTAL",
                                fileDup, true);
                DocumentoVersion v2 = versionRepository.findByDocumentoIdAndEsActualTrue(doc2Id).orElseThrow();

                assertThat(v2.getRutaRelativa()).isNotEqualTo(v1.getRutaRelativa());
                assertThat(Files.exists(fileStorageService.resolveSafePath(v1.getRutaRelativa()))).isTrue();
                assertThat(Files.exists(fileStorageService.resolveSafePath(v2.getRutaRelativa()))).isTrue();
                assertThat(doc1.getCodigo()).isNotBlank();
        }

        @Test
        void escenarios11a13_creacionVersionesConservacionYControlConcurrencia() throws Exception {
                AuthSession session = login(respCont.getUsername(), TEST_PWD);

                byte[] v1Bytes = crearPdfBytes("VERSION-1-" + suffix);
                MockMultipartFile v1File = new MockMultipartFile("archivo", "contrato-v1.pdf", "application/pdf",
                                v1Bytes);
                long docId = subirDocumentoMultipart(session, "Contrato Versionado " + suffix, "DEPARTAMENTAL", v1File,
                                false);
                DocumentoVersion v1 = versionRepository.findByDocumentoIdAndEsActualTrue(docId).orElseThrow();

                // 11. Crear versión 2
                byte[] v2Bytes = crearPdfBytes("VERSION-2-" + suffix);
                MockMultipartFile v2File = new MockMultipartFile("archivo", "contrato-v2.pdf", "application/pdf",
                                v2Bytes);
                mockMvc.perform(multipart("/api/documentos/" + docId + "/versiones")
                                .file(v2File)
                                .param("comentarioVersion", "Adenda firmada")
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.numeroVersion").value(2))
                                .andExpect(jsonPath("$.esActual").value(true));

                // 12. Verificar que v1 se conserva con esActual = false y sigue descargable
                DocumentoVersion v1Reloaded = versionRepository.findById(v1.getId()).orElseThrow();
                assertThat(v1Reloaded.getEsActual()).isFalse();
                mockMvc.perform(get("/api/documentos/" + docId + "/versiones/" + v1.getId() + "/archivo")
                                .session(session.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(content().bytes(v1Bytes));

                // 13. Control de concurrencia: dos hilos creando versiones sobre el mismo
                // documento
                byte[] hiloABytes = crearPdfBytes("CONC-A-" + suffix);
                byte[] hiloBBytes = crearPdfBytes("CONC-B-" + suffix);

                ExecutorService pool = Executors.newFixedThreadPool(2);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                CustomUserDetails respDetails = new CustomUserDetails(respCont);

                Future<DocumentoVersionResponse> f1 = pool.submit(() -> {
                        SecurityContextHolder.getContext().setAuthentication(
                                        new UsernamePasswordAuthenticationToken(respDetails, null,
                                                        respDetails.getAuthorities()));
                        try {
                                ready.countDown();
                                start.await();
                                return documentoVersionService.crearNuevaVersion(
                                                docId,
                                                new MockMultipartFile("archivo", "conc-a.pdf", "application/pdf",
                                                                hiloABytes),
                                                "Concurrencia A",
                                                false);
                        } finally {
                                SecurityContextHolder.clearContext();
                        }
                });

                Future<DocumentoVersionResponse> f2 = pool.submit(() -> {
                        SecurityContextHolder.getContext().setAuthentication(
                                        new UsernamePasswordAuthenticationToken(respDetails, null,
                                                        respDetails.getAuthorities()));
                        try {
                                ready.countDown();
                                start.await();
                                return documentoVersionService.crearNuevaVersion(
                                                docId,
                                                new MockMultipartFile("archivo", "conc-b.pdf", "application/pdf",
                                                                hiloBBytes),
                                                "Concurrencia B",
                                                false);
                        } finally {
                                SecurityContextHolder.clearContext();
                        }
                });

                ready.await();
                start.countDown();
                DocumentoVersionResponse r1 = f1.get();
                DocumentoVersionResponse r2 = f2.get();
                pool.shutdown();

                assertThat(Set.of(r1.numeroVersion(), r2.numeroVersion())).containsExactlyInAnyOrder(3, 4);

                List<DocumentoVersion> todas = versionRepository.findAllByDocumentoIdOrderByNumeroVersionDesc(docId);
                assertThat(todas).hasSize(4);
                assertThat(todas.stream().filter(v -> Boolean.TRUE.equals(v.getEsActual())).count()).isEqualTo(1);
                assertThat(documentoRepository.findById(docId).orElseThrow().getVersionActual()).isEqualTo(4);
                assertThat(auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                                AuditAction.NUEVA_VERSION_DOCUMENTO.name())).isNotEmpty();
        }

        @Test
        void escenarios14a17_descargaVisualizacionDenegacionYPathTraversal() throws Exception {
                AuthSession contSession = login(respCont.getUsername(), TEST_PWD);
                AuthSession venSession = login(empVen.getUsername(), TEST_PWD);

                byte[] pdfBytes = crearPdfBytes("PREVIEW-" + suffix);
                long pdfDocId = subirDocumentoMultipart(
                                contSession, "PDF Confidencial " + suffix, "CONFIDENCIAL",
                                new MockMultipartFile("archivo", "confidencial.pdf", "application/pdf", pdfBytes),
                                false);

                byte[] docxBytes = crearDocxValido("DOCX-" + suffix);
                long docxDocId = subirDocumentoMultipart(
                                contSession, "DOCX Depto " + suffix, "DEPARTAMENTAL",
                                new MockMultipartFile("archivo", "plantilla.docx", "application/octet-stream",
                                                docxBytes),
                                false);

                // 14. Descarga autorizada
                mockMvc.perform(get("/api/documentos/" + pdfDocId + "/archivo")
                                .param("preview", "false")
                                .session(contSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType("application/pdf"))
                                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                                .andExpect(content().bytes(pdfBytes));

                // 15. Denegación no autorizada
                mockMvc.perform(get("/api/documentos/" + pdfDocId + "/archivo")
                                .session(venSession.httpSession()))
                                .andExpect(status().isForbidden());

                // 16. Visualización inline para PDF y forzado a attachment para DOCX
                mockMvc.perform(get("/api/documentos/" + pdfDocId + "/archivo")
                                .param("preview", "true")
                                .session(contSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Content-Disposition", containsString("inline")))
                                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

                mockMvc.perform(get("/api/documentos/" + docxDocId + "/archivo")
                                .param("preview", "true")
                                .session(contSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Content-Disposition", containsString("attachment")));

                // 17. Prevención de path traversal en nombre original de subida
                MockMultipartFile traversalFile = new MockMultipartFile(
                                "archivo", "../../etc/passwd.pdf", "application/pdf", pdfBytes);
                mockMvc.perform(multipart("/api/documentos")
                                .file(metadataPart("Traversal", "DEPARTAMENTAL"))
                                .file(traversalFile)
                                .session(contSession.httpSession())
                                .cookie(contSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", contSession.xsrfHeader()))
                                .andExpect(status().isBadRequest());
        }

        @Test
        void escenarios18a20_antivirusRequireVerifiedArchivoInexistenteYCompensacionRollback() throws Exception {
                AuthSession session = login(respCont.getUsername(), TEST_PWD);

                // 18a. Cuando requireVerified = true, bloquea subida si el antivirus no
                // devuelve LIMPIO
                appProperties.getAntivirus().setRequireVerified(true);
                try {
                        MockMultipartFile pdfSinVerificar = new MockMultipartFile(
                                        "archivo", "sin-av.pdf", "application/pdf", crearPdfBytes("REQ-AV-" + suffix));
                        mockMvc.perform(multipart("/api/documentos")
                                        .file(metadataPart("Bloqueado sin AV", "DEPARTAMENTAL"))
                                        .file(pdfSinVerificar)
                                        .session(session.httpSession())
                                        .cookie(session.xsrfCookie())
                                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                        .andExpect(status().isBadRequest())
                                        .andExpect(jsonPath("$.message", containsString("LIMPIO")));
                } finally {
                        appProperties.getAntivirus().setRequireVerified(false);
                }

                // 18b. Bloqueo de descarga si la versión está marcada como INFECTADO
                byte[] bytesV1 = crearPdfBytes("COMP-" + suffix);
                long docId = subirDocumentoMultipart(
                                session, "Documento Compensación " + suffix, "DEPARTAMENTAL",
                                new MockMultipartFile("archivo", "base.pdf", "application/pdf", bytesV1), false);
                DocumentoVersion v1 = versionRepository.findByDocumentoIdAndEsActualTrue(docId).orElseThrow();

                // 20a. Compensación ante rollback: el archivo huérfano debe eliminarse y v1
                // permanecer intacto
                long archivosAntes;
                try (var stream = Files.walk(TEMP_ROOT.resolve("repo"))) {
                        archivosAntes = stream.filter(Files::isRegularFile).count();
                }
                CustomUserDetails respDetails = new CustomUserDetails(respCont);
                SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(respDetails, null,
                                                respDetails.getAuthorities()));
                try {
                        byte[] bytesRollback = crearPdfBytes("ROLLBACK-" + suffix);
                        transactionTemplate.execute(status -> {
                                documentoVersionService.crearNuevaVersion(
                                                docId,
                                                new MockMultipartFile("archivo", "rollback.pdf", "application/pdf",
                                                                bytesRollback),
                                                "Debe revertirse",
                                                false);
                                status.setRollbackOnly();
                                return null;
                        });
                } finally {
                        SecurityContextHolder.clearContext();
                }
                long archivosDespues;
                try (var stream = Files.walk(TEMP_ROOT.resolve("repo"))) {
                        archivosDespues = stream.filter(Files::isRegularFile).count();
                }
                assertThat(archivosDespues).isEqualTo(archivosAntes);
                assertThat(Files.exists(fileStorageService.resolveSafePath(v1.getRutaRelativa()))).isTrue();

                // 20b. Archivo físico inexistente -> 404 sin exponer ruta y registra
                // ERROR_ALMACENAMIENTO
                Files.deleteIfExists(fileStorageService.resolveSafePath(v1.getRutaRelativa()));
                MvcResult missingRes = mockMvc.perform(get("/api/documentos/" + docId + "/archivo")
                                .session(session.httpSession()))
                                .andExpect(status().isNotFound())
                                .andReturn();
                assertThat(missingRes.getResponse().getContentAsString()).doesNotContain(TEMP_ROOT.toString());

                // 18b. Estado INFECTADO bloquea acceso con 403
                v1.setEstadoAntivirus(EstadoAntivirus.INFECTADO);
                versionRepository.save(v1);
                mockMvc.perform(get("/api/documentos/" + docId + "/archivo")
                                .session(session.httpSession()))
                                .andExpect(status().isForbidden());

                // 19. Auditoría registrada (sin rutas físicas ni secretos)
                List<Auditoria> accionesStorage = auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                                AuditAction.ERROR_ALMACENAMIENTO.name());
                assertThat(accionesStorage).isNotEmpty();
                assertThat(auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                                AuditAction.CREACION_DOCUMENTO.name())).isNotEmpty();
                assertThat(auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                                AuditAction.ACCESO_DENEGADO.name())).isNotEmpty();
                for (Auditoria a : accionesStorage) {
                        if (a.getDetalles() != null) {
                                assertThat(a.getDetalles()).doesNotContain(TEMP_ROOT.toString());
                        }
                }
        }

        private long subirDocumentoMultipart(
                        AuthSession session,
                        String nombre,
                        String nivelConfidencialidad,
                        MockMultipartFile archivo,
                        boolean confirmarDuplicado) throws Exception {
                MvcResult result = mockMvc.perform(multipart("/api/documentos")
                                .file(metadataPart(nombre, nivelConfidencialidad))
                                .file(archivo)
                                .param("confirmarDuplicado", String.valueOf(confirmarDuplicado))
                                .session(session.httpSession())
                                .cookie(session.xsrfCookie())
                                .header("X-XSRF-TOKEN", session.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andReturn();
                long id = objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asLong();
                createdDocIds.add(id);
                return id;
        }

        private MockMultipartFile metadataPart(String nombre, String nivelConfidencialidad) {
                String json = """
                                {
                                  "nombre": "%s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "%s",
                                  "origenRegistro": "NUEVO_DOCUMENTO"
                                }
                                """.formatted(
                                nombre,
                                catFact.getId(),
                                nivelConfidencialidad.equals("DEPARTAMENTAL") && nombre.contains("Copia")
                                                ? deptoVen.getId()
                                                : deptoCont.getId(),
                                nivelConfidencialidad);
                return new MockMultipartFile("metadata", "", MediaType.APPLICATION_JSON_VALUE,
                                json.getBytes(StandardCharsets.UTF_8));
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
                                .apellidos("Almacenamiento")
                                .departamento(depto)
                                .roles(Set.of(rol))
                                .puedeSubirDocumentos(true)
                                .activo(true)
                                .requiereCambioPassword(false)
                                .build());
                createdUserIds.add(u.getId());
                return u;
        }

        private byte[] crearPdfBytes(String marker) {
                return ("%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%" + marker + "\ntrailer\n<<>>\n%%EOF\n")
                                .getBytes(StandardCharsets.UTF_8);
        }

        private byte[] crearPngBytes(String marker) {
                byte[] header = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49,
                                0x48, 0x44, 0x52 };
                byte[] tail = marker.getBytes(StandardCharsets.UTF_8);
                byte[] out = new byte[header.length + tail.length];
                System.arraycopy(header, 0, out, 0, header.length);
                System.arraycopy(tail, 0, out, header.length, tail.length);
                return out;
        }

        private byte[] crearDocxValido(String texto) throws IOException {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (ZipOutputStream zos = new ZipOutputStream(baos)) {
                        zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
                        zos.write("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>"
                                        .getBytes(StandardCharsets.UTF_8));
                        zos.closeEntry();

                        zos.putNextEntry(new ZipEntry("word/document.xml"));
                        zos.write(("<w:document><w:body><w:p><w:r><w:t>" + texto
                                        + "</w:t></w:r></w:p></w:body></w:document>")
                                        .getBytes(StandardCharsets.UTF_8));
                        zos.closeEntry();
                }
                return baos.toByteArray();
        }

        private String sha256Hex(byte[] bytes) throws Exception {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        }

        private record AuthSession(
                        MockHttpSession httpSession,
                        Cookie xsrfCookie,
                        String xsrfHeader,
                        JsonNode loginBody) {
        }
}
