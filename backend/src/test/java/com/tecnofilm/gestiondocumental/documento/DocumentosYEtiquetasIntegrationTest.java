package com.tecnofilm.gestiondocumental.documento;

import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Etiqueta;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.EtiquetaRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.LoginRateLimiterService;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentosYEtiquetasIntegrationTest {

    private static final String TEST_PWD = "DocsTest#2026!";
    private static final Path TEMP_ROOT = crearDirTemporal();

    @DynamicPropertySource
    static void configureProps(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
        registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
        registry.add("app.ocr.auto-trigger-on-upload", () -> "false");
        registry.add("app.ocr.recovery-enabled", () -> "false");
    }

    private static Path crearDirTemporal() {
        try {
            return Files.createTempDirectory("tecnofilm-docs-75-test-");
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
    private UsuarioRepository usuarioRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private CategoriaDocumentoRepository categoriaRepository;

    @Autowired
    private EtiquetaRepository etiquetaRepository;

    @Autowired
    private RolRepository rolRepository;

    @Autowired
    private DocumentoRepository documentoRepository;

    @Autowired
    private DocumentoPermisoRepository permisoRepository;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdDocIds = new ArrayList<>();

    private String suffix;
    private Departamento deptoSis;
    private Departamento deptoCont;
    private Departamento deptoVen;
    private CategoriaDocumento catFact;
    private CategoriaDocumento catMemo;
    private Etiqueta etiquetaVigente;

    private Usuario adminTi;
    private Usuario respCont;
    private Usuario empVenConSubida;
    private Usuario empVenSinSubida;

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
        catMemo = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(c -> "MEMO".equals(c.getCodigo())).findFirst().orElseThrow();
        etiquetaVigente = etiquetaRepository.findAllByActivoTrueOrderByNombreAsc().stream()
                .findFirst().orElseThrow();

        Rol rolAdmin = rolRepository.findByNombre("ADMIN_TI").orElseThrow();
        Rol rolResp = rolRepository.findByNombre("RESPONSABLE_AREA").orElseThrow();
        Rol rolEmp = rolRepository.findByNombre("EMPLEADO").orElseThrow();

        adminTi = crearUsuario("doc75.admin." + suffix, deptoSis, rolAdmin, true);
        respCont = crearUsuario("doc75.resp." + suffix, deptoCont, rolResp, true);
        empVenConSubida = crearUsuario("doc75.emp.si." + suffix, deptoVen, rolEmp, true);
        empVenSinSubida = crearUsuario("doc75.emp.no." + suffix, deptoVen, rolEmp, false);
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
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    @BeforeEach
    void resetRateLimiter() {
        rateLimiterService.clearAll();
    }

    @Test
    void etiquetasEndpoint_protegidoYListaEtiquetasActivasOrdenadas() throws Exception {
        mockMvc.perform(get("/api/etiquetas"))
                .andExpect(status().isUnauthorized());

        AuthSession session = login(empVenSinSubida.getUsername());
        mockMvc.perform(get("/api/etiquetas").session(session.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(6)))
                .andExpect(jsonPath("$[0].id").isNumber())
                .andExpect(jsonPath("$[0].nombre").isString())
                .andExpect(jsonPath("$[0].colorHex").isString());
    }

    @Test
    void registroMultipart_yConfirmacionDuplicadoSha256_yPermisosDeSubida() throws Exception {
        byte[] pdfBytes = crearPdfMinimo("Factura prueba 7.5 " + suffix);
        String metadataJson = """
                {
                  "nombre": "Factura Compra %s",
                  "categoriaId": %d,
                  "departamentoId": %d,
                  "fechaDocumento": "2026-11-26",
                  "numeroDocumento": "F001-000123",
                  "proveedor": "Industrias Prueba SAC",
                  "rucEmisor": "20123456789",
                  "nivelConfidencialidad": "DEPARTAMENTAL",
                  "etiquetaIds": [%d]
                }
                """.formatted(suffix, catFact.getId(), deptoVen.getId(), etiquetaVigente.getId());

        // EMPLEADO sin permiso de subida -> 403
        AuthSession sinPermiso = login(empVenSinSubida.getUsername());
        mockMvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("metadata", "metadata.json", MediaType.APPLICATION_JSON_VALUE,
                                metadataJson.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("archivo", "factura.pdf", MediaType.APPLICATION_PDF_VALUE, pdfBytes))
                        .session(sinPermiso.httpSession())
                        .cookie(sinPermiso.xsrfCookie())
                        .header("X-XSRF-TOKEN", sinPermiso.xsrfHeader()))
                .andExpect(status().isForbidden());

        // EMPLEADO con permiso de subida -> 201 Created
        AuthSession conPermiso = login(empVenConSubida.getUsername());
        MvcResult firstUpload = mockMvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("metadata", "metadata.json", MediaType.APPLICATION_JSON_VALUE,
                                metadataJson.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("archivo", "factura.pdf", MediaType.APPLICATION_PDF_VALUE, pdfBytes))
                        .session(conPermiso.httpSession())
                        .cookie(conPermiso.xsrfCookie())
                        .header("X-XSRF-TOKEN", conPermiso.xsrfHeader()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Factura Compra " + suffix))
                .andExpect(jsonPath("$.etiquetas[0].id").value(etiquetaVigente.getId()))
                .andReturn();

        Long doc1Id = objectMapper.readTree(firstUpload.getResponse().getContentAsString()).path("id").asLong();
        createdDocIds.add(doc1Id);

        // Mismo archivo SHA-256 sin confirmarDuplicado -> 409 Conflict con duplicadoDetectado=true
        String secondMetadata = """
                {
                  "nombre": "Factura Duplicada %s",
                  "categoriaId": %d,
                  "departamentoId": %d,
                  "fechaDocumento": "2026-11-26",
                  "nivelConfidencialidad": "DEPARTAMENTAL"
                }
                """.formatted(suffix, catFact.getId(), deptoVen.getId());

        mockMvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("metadata", "metadata.json", MediaType.APPLICATION_JSON_VALUE,
                                secondMetadata.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("archivo", "factura-copia.pdf", MediaType.APPLICATION_PDF_VALUE, pdfBytes))
                        .session(conPermiso.httpSession())
                        .cookie(conPermiso.xsrfCookie())
                        .header("X-XSRF-TOKEN", conPermiso.xsrfHeader()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.duplicadoDetectado").value(true))
                .andExpect(jsonPath("$.cantidadCoincidencias").value(1));

        // Reenvío con confirmarDuplicado=true -> 201 Created como documento independiente
        MvcResult confirmedUpload = mockMvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("metadata", "metadata.json", MediaType.APPLICATION_JSON_VALUE,
                                secondMetadata.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("archivo", "factura-copia.pdf", MediaType.APPLICATION_PDF_VALUE, pdfBytes))
                        .param("confirmarDuplicado", "true")
                        .session(conPermiso.httpSession())
                        .cookie(conPermiso.xsrfCookie())
                        .header("X-XSRF-TOKEN", conPermiso.xsrfHeader()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Factura Duplicada " + suffix))
                .andReturn();

        Long doc2Id = objectMapper.readTree(confirmedUpload.getResponse().getContentAsString()).path("id").asLong();
        createdDocIds.add(doc2Id);
        assertThat(doc2Id).isNotEqualTo(doc1Id);
    }

    @Test
    void listadoPaginadoYFiltros_respetanConfidencialidad() throws Exception {
        AuthSession respSession = login(respCont.getUsername());
        String confMetadata = """
                {
                  "nombre": "Memorando Confidencial %s",
                  "categoriaId": %d,
                  "departamentoId": %d,
                  "fechaDocumento": "2026-11-20",
                  "nivelConfidencialidad": "CONFIDENCIAL"
                }
                """.formatted(suffix, catMemo.getId(), deptoCont.getId());

        MvcResult confRes = mockMvc.perform(multipart("/api/documentos")
                        .file(new MockMultipartFile("metadata", "metadata.json", MediaType.APPLICATION_JSON_VALUE,
                                confMetadata.getBytes(StandardCharsets.UTF_8)))
                        .file(new MockMultipartFile("archivo", "memo.pdf", MediaType.APPLICATION_PDF_VALUE,
                                crearPdfMinimo("Memo Confidencial " + suffix)))
                        .session(respSession.httpSession())
                        .cookie(respSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                .andExpect(status().isCreated())
                .andReturn();
        Long confId = objectMapper.readTree(confRes.getResponse().getContentAsString()).path("id").asLong();
        createdDocIds.add(confId);

        // Resp. Contabilidad lo ve en listado y al filtrar por categoría MEMO
        mockMvc.perform(get("/api/documentos/buscar")
                        .param("categoriaId", String.valueOf(catMemo.getId()))
                        .param("fechaDesde", "2026-11-01")
                        .param("fechaHasta", "2026-11-30")
                        .param("estado", "ACTIVO")
                        .param("page", "0")
                        .param("size", "10")
                        .session(respSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(confId.intValue())));

        // ADMIN_TI no debe ver ese documento CONFIDENCIAL en /api/documentos ni en /api/documentos/buscar
        AuthSession adminSession = login(adminTi.getUsername());
        mockMvc.perform(get("/api/documentos")
                        .param("page", "0")
                        .param("size", "20")
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(confId.intValue()))));

        mockMvc.perform(get("/api/documentos/buscar")
                        .param("nombre", "Memorando Confidencial " + suffix)
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(confId.intValue()))));
    }

    private byte[] crearPdfMinimo(String text) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText(text);
                stream.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private AuthSession login(String username) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie xsrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrfCookie).isNotNull();

        String loginJson = "{\"username\":\"" + username + "\",\"password\":\"" + TEST_PWD + "\"}";
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        assertThat(body.path("username").asString()).isEqualTo(username);
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        Cookie cookieAfter = loginResult.getResponse().getCookie("XSRF-TOKEN");
        Cookie activeCookie = cookieAfter != null ? cookieAfter : xsrfCookie;
        return new AuthSession(session, activeCookie, activeCookie.getValue());
    }

    private Usuario crearUsuario(String username, Departamento depto, Rol rol, boolean puedeSubir) {
        Usuario u = usuarioRepository.save(Usuario.builder()
                .username(username)
                .email(username + "@tecnofilm.local")
                .passwordHash(passwordEncoder.encode(TEST_PWD))
                .nombres("Usuario")
                .apellidos("Docs75")
                .departamento(depto)
                .roles(Set.of(rol))
                .puedeSubirDocumentos(puedeSubir)
                .activo(true)
                .requiereCambioPassword(false)
                .build());
        createdUserIds.add(u.getId());
        return u;
    }

    private record AuthSession(MockHttpSession httpSession, Cookie xsrfCookie, String xsrfHeader) {
    }
}
