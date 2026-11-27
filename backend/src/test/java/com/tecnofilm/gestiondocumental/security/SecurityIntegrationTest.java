package com.tecnofilm.gestiondocumental.security;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.entity.enums.OrigenRegistro;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecurityIntegrationTest {

    private static final String TEST_PWD = "Seguridad#2026!";
    private static final Path TEMP_ROOT = crearDirTemporal();

    @DynamicPropertySource
    static void configureStorage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
        registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
    }

    private static Path crearDirTemporal() {
        try {
            return Files.createTempDirectory("tecnofilm-sec-test-");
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
    private RolRepository rolRepository;

    @Autowired
    private DocumentoRepository documentoRepository;

    @Autowired
    private DocumentoVersionRepository versionRepository;

    @Autowired
    private OcrResultadoRepository ocrRepository;

    @Autowired
    private DocumentoPermisoRepository permisoRepository;

    @Autowired
    private AuditoriaRepository auditoriaRepository;

    @Value("${server.servlet.session.cookie.http-only:false}")
    private boolean sessionCookieHttpOnly;

    @Value("${server.servlet.session.cookie.same-site:}")
    private String sessionCookieSameSite;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdDocIds = new ArrayList<>();

    private String suffix;
    private Departamento deptoSis;
    private Departamento deptoCont;
    private Departamento deptoVen;
    private CategoriaDocumento catFact;

    private Usuario adminTi;
    private Usuario respCont;
    private Usuario empContNoSubida;
    private Usuario empVenConSubida;
    private Usuario empInactivo;
    private Usuario empCambioPwd;

    private Documento docPublico;
    private Documento docDepCont;
    private Documento docConfCont;
    private Documento docRestCont;

    @BeforeAll
    void setupFixtures() throws Exception {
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

        adminTi = crearUsuario("sec.admin." + suffix, deptoSis, rolAdmin, true, true, false);
        respCont = crearUsuario("sec.resp.cont." + suffix, deptoCont, rolResp, true, true, false);
        empContNoSubida = crearUsuario("sec.emp.cont." + suffix, deptoCont, rolEmp, false, true, false);
        empVenConSubida = crearUsuario("sec.emp.ven." + suffix, deptoVen, rolEmp, true, true, false);
        empInactivo = crearUsuario("sec.inactivo." + suffix, deptoVen, rolEmp, true, false, false);
        empCambioPwd = crearUsuario("sec.pwd." + suffix, deptoVen, rolEmp, true, true, true);

        docPublico = crearDocumentoConVersionYOcr(
                "DOC-SEC-PUB-" + suffix, "Política Pública Interna " + suffix,
                deptoCont, respCont, NivelConfidencialidad.PUBLICO_INTERNO,
                "Texto público interno de prueba OCR");
        docDepCont = crearDocumentoConVersionYOcr(
                "DOC-SEC-DEP-" + suffix, "Comprobante Departamental Contabilidad " + suffix,
                deptoCont, respCont, NivelConfidencialidad.DEPARTAMENTAL,
                "Factura departamental exclusiva de contabilidad");
        docConfCont = crearDocumentoConVersionYOcr(
                "DOC-SEC-CONF-" + suffix, "Planilla Confidencial Contabilidad " + suffix,
                deptoCont, respCont, NivelConfidencialidad.CONFIDENCIAL,
                "Contenido confidencial financiero de contabilidad");
        docRestCont = crearDocumentoConVersionYOcr(
                "DOC-SEC-REST-" + suffix, "Contrato Restringido Dirección " + suffix,
                deptoCont, respCont, NivelConfidencialidad.RESTRINGIDO,
                "Contenido altamente restringido solo por permiso");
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
    void escenario01_loginCorrectoYConfiguracionCookieHttpOnly() throws Exception {
        assertThat(sessionCookieHttpOnly).isTrue();
        assertThat(sessionCookieSameSite).isEqualToIgnoringCase("lax");

        AuthSession session = login(adminTi.getUsername(), TEST_PWD);
        assertThat(session.httpSession().isInvalid()).isFalse();
        assertThat(session.loginBody().path("username").asString()).isEqualTo(adminTi.getUsername());
        assertThat(session.loginBody().path("departamentoCodigo").asString()).isEqualTo("SIS");
        assertThat(session.xsrfCookie().isHttpOnly()).isFalse();
    }

    @Test
    void escenario02_loginContrasenaIncorrectaYRateLimiting() throws Exception {
        CsrfContext csrf = obtenerCsrf(null);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .cookie(csrf.xsrfCookie())
                            .header("X-XSRF-TOKEN", csrf.cookieValue())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson(empVenConSubida.getUsername(), "ClaveIncorrecta#99")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Credenciales inválidas o cuenta no disponible"));
        }

        // El sexto intento debe ser bloqueado por rate limiting (HTTP 429)
        mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.xsrfCookie())
                        .header("X-XSRF-TOKEN", csrf.cookieValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(empVenConSubida.getUsername(), "ClaveIncorrecta#99")))
                .andExpect(status().isTooManyRequests());

        List<Auditoria> fallos = auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.LOGIN_FALLIDO.name());
        assertThat(fallos).anyMatch(a -> empVenConSubida.getUsername().equals(a.getUsernameIntento()));
    }

    @Test
    void escenario03_loginUsuarioInactivo() throws Exception {
        CsrfContext csrf = obtenerCsrf(null);

        mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf.xsrfCookie())
                        .header("X-XSRF-TOKEN", csrf.cookieValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(empInactivo.getUsername(), TEST_PWD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Credenciales inválidas o cuenta no disponible"));

        List<Auditoria> fallos = auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.LOGIN_FALLIDO.name());
        assertThat(fallos).anyMatch(a -> empInactivo.getUsername().equals(a.getUsernameIntento()));
    }

    @Test
    void escenario04_cambioObligatorioDeContrasena() throws Exception {
        AuthSession session = login(empCambioPwd.getUsername(), TEST_PWD);
        assertThat(session.loginBody().path("requiereCambioPassword").asBoolean()).isTrue();
        String sessionIdInicial = session.httpSession().getId();

        // Bloqueado en módulos de negocio
        mockMvc.perform(get("/api/documentos").session(session.httpSession()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("cambiar su contraseña inicial")));
        mockMvc.perform(get("/api/departamentos").session(session.httpSession()))
                .andExpect(status().isForbidden());

        // Permitido en /api/auth/me
        mockMvc.perform(get("/api/auth/me").session(session.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiereCambioPassword").value(true));

        // Rechaza contraseña débil
        mockMvc.perform(post("/api/auth/change-password")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passwordActual\":\"" + TEST_PWD + "\",\"passwordNueva\":\"debil\"}"))
                .andExpect(status().isBadRequest());

        // Cambio exitoso con contraseña fuerte
        String nuevaClave = "NuevaClave#2026!";
        mockMvc.perform(post("/api/auth/change-password")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passwordActual\":\"" + TEST_PWD + "\",\"passwordNueva\":\"" + nuevaClave + "\"}"))
                .andExpect(status().isNoContent());

        // Verifica rotación de sesión y desbloqueo de módulos
        assertThat(session.httpSession().getId()).isNotEqualTo(sessionIdInicial);
        mockMvc.perform(get("/api/documentos").session(session.httpSession()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").session(session.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiereCambioPassword").value(false));
    }

    @Test
    void escenario05_consultaUsuarioAutenticadoYNingunEndpointSensibleAbierto() throws Exception {
        // Todos los endpoints sensibles deben rechazar peticiones anónimas con 401
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/documentos")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/documentos/buscar")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/usuarios")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/departamentos")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/categorias")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auditoria")).andExpect(status().isUnauthorized());

        AuthSession session = login(respCont.getUsername(), TEST_PWD);
        mockMvc.perform(get("/api/auth/me").session(session.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(respCont.getUsername()))
                .andExpect(jsonPath("$.roles[0]").value("RESPONSABLE_AREA"));
    }

    @Test
    void escenario06_logoutEInvalidacionDeSesion() throws Exception {
        AuthSession session = login(empVenConSubida.getUsername(), TEST_PWD);

        mockMvc.perform(post("/api/auth/logout")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader()))
                .andExpect(status().isNoContent());

        assertThat(session.httpSession().isInvalid()).isTrue();

        mockMvc.perform(get("/api/auth/me").session(session.httpSession()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void escenario07_proteccionCsrfActivaEnLoginDocumentosYLogout() throws Exception {
        // Sin CSRF en login -> 403
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(adminTi.getUsername(), TEST_PWD)))
                .andExpect(status().isForbidden());

        AuthSession session = login(respCont.getUsername(), TEST_PWD);

        // Sin CSRF en creación documental -> 403
        mockMvc.perform(post("/api/documentos")
                        .session(session.httpSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Sin CSRF\"}"))
                .andExpect(status().isForbidden());

        // Sin CSRF en logout -> 403
        mockMvc.perform(post("/api/auth/logout")
                        .session(session.httpSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void escenario08_accesoPermitidoYDenegadoSegunRol() throws Exception {
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);
        AuthSession respSession = login(respCont.getUsername(), TEST_PWD);
        AuthSession empNoSubidaSession = login(empContNoSubida.getUsername(), TEST_PWD);
        AuthSession empSubidaSession = login(empVenConSubida.getUsername(), TEST_PWD);

        // ADMIN_TI accede a administración y auditoría
        mockMvc.perform(get("/api/usuarios").session(adminSession.httpSession())).andExpect(status().isOk());
        mockMvc.perform(get("/api/auditoria").session(adminSession.httpSession())).andExpect(status().isOk());

        // RESPONSABLE_AREA y EMPLEADO rechazados en módulos administrativos
        mockMvc.perform(get("/api/usuarios").session(respSession.httpSession())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auditoria").session(respSession.httpSession())).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/departamentos")
                        .session(respSession.httpSession())
                        .cookie(respSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"TEST\",\"nombre\":\"Test\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/usuarios").session(empSubidaSession.httpSession())).andExpect(status().isForbidden());

        // EMPLEADO con puede_subir_documentos = false no puede registrar documentos
        String payloadCont = crearDocumentoJson("Doc bloqueado", deptoCont.getId(), "DEPARTAMENTAL");
        mockMvc.perform(post("/api/documentos")
                        .session(empNoSubidaSession.httpSession())
                        .cookie(empNoSubidaSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", empNoSubidaSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadCont))
                .andExpect(status().isForbidden());

        // EMPLEADO con puede_subir_documentos = true sí registra en su departamento
        String payloadVen = crearDocumentoJson("Doc venta autorizado " + suffix, deptoVen.getId(), "DEPARTAMENTAL");
        MvcResult creadoRes = mockMvc.perform(post("/api/documentos")
                        .session(empSubidaSession.httpSession())
                        .cookie(empSubidaSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", empSubidaSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadVen))
                .andExpect(status().isCreated())
                .andReturn();
        long idCreado = objectMapper.readTree(creadoRes.getResponse().getContentAsString()).path("id").asLong();
        createdDocIds.add(idCreado);
    }

    @Test
    void escenario09_denegacionEntreDepartamentos() throws Exception {
        AuthSession venSession = login(empVenConSubida.getUsername(), TEST_PWD);

        // No puede acceder por ID al documento departamental de Contabilidad
        mockMvc.perform(get("/api/documentos/" + docDepCont.getId()).session(venSession.httpSession()))
                .andExpect(status().isForbidden());

        // Sí puede ver el documento público interno
        mockMvc.perform(get("/api/documentos/" + docPublico.getId()).session(venSession.httpSession()))
                .andExpect(status().isOk());

        // En listado y búsqueda no aparece el documento departamental de Contabilidad
        mockMvc.perform(get("/api/documentos/buscar")
                        .param("codigo", docDepCont.getCodigo())
                        .session(venSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void escenario10_accesoADocumentosConfidenciales() throws Exception {
        AuthSession respContSession = login(respCont.getUsername(), TEST_PWD);
        AuthSession empContSession = login(empContNoSubida.getUsername(), TEST_PWD);
        AuthSession empVenSession = login(empVenConSubida.getUsername(), TEST_PWD);

        // RESPONSABLE_AREA del mismo departamento accede al documento CONFIDENCIAL
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(respContSession.httpSession()))
                .andExpect(status().isOk());

        // EMPLEADO del mismo departamento y de otro departamento sin permiso explícito -> 403
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(empContSession.httpSession()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(empVenSession.httpSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void escenario11_permisosExplicitosVigenciaYRevocacion() throws Exception {
        AuthSession respContSession = login(respCont.getUsername(), TEST_PWD);
        AuthSession empContSession = login(empContNoSubida.getUsername(), TEST_PWD);
        AuthSession empVenSession = login(empVenConSubida.getUsername(), TEST_PWD);

        // Otorgar permiso de lectura SIN descarga a empContNoSubida sobre docConfCont
        MvcResult permRes = mockMvc.perform(post("/api/documentos/" + docConfCont.getId() + "/permisos")
                        .session(respContSession.httpSession())
                        .cookie(respContSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respContSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + empContNoSubida.getId()
                                + ",\"puedeVer\":true,\"puedeDescargar\":false,\"puedeEditar\":false,\"motivo\":\"Revisión puntual\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long permisoId = objectMapper.readTree(permRes.getResponse().getContentAsString()).path("id").asLong();

        // Puede ver y previsualizar, pero NO descargar
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(empContSession.httpSession()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/archivo")
                        .param("preview", "true")
                        .session(empContSession.httpSession()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/archivo")
                        .param("preview", "false")
                        .session(empContSession.httpSession()))
                .andExpect(status().isForbidden());

        // Permiso expirado para empVenConSubida -> denegado
        LocalDateTime expirado = LocalDateTime.now().minusMinutes(5);
        mockMvc.perform(post("/api/documentos/" + docConfCont.getId() + "/permisos")
                        .session(respContSession.httpSession())
                        .cookie(respContSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respContSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + empVenConSubida.getId()
                                + ",\"puedeVer\":true,\"puedeDescargar\":true,\"expiraEn\":\"" + expirado + "\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(empVenSession.httpSession()))
                .andExpect(status().isForbidden());

        // Revocar permiso de empContNoSubida -> vuelve a 403
        mockMvc.perform(delete("/api/documentos/" + docConfCont.getId() + "/permisos/" + permisoId)
                        .session(respContSession.httpSession())
                        .cookie(respContSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respContSession.xsrfHeader()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(empContSession.httpSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void escenario12_restriccionAdminTiEnConfidencialesYRestringidos() throws Exception {
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);
        AuthSession respContSession = login(respCont.getUsername(), TEST_PWD);

        // ADMIN_TI puede ver DEPARTAMENTAL pero NO CONFIDENCIAL ni RESTRINGIDO sin permiso explícito
        mockMvc.perform(get("/api/documentos/" + docDepCont.getId()).session(adminSession.httpSession()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(adminSession.httpSession()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documentos/" + docRestCont.getId()).session(adminSession.httpSession()))
                .andExpect(status().isForbidden());

        // Tampoco aparecen en listados ni búsquedas para ADMIN_TI
        mockMvc.perform(get("/api/documentos").param("size", "50").session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].codigo", not(hasItem(docConfCont.getCodigo()))))
                .andExpect(jsonPath("$.content[*].codigo", not(hasItem(docRestCont.getCodigo()))));

        // ADMIN_TI NO puede auto-otorgarse acceso sobre un documento CONFIDENCIAL
        mockMvc.perform(post("/api/documentos/" + docConfCont.getId() + "/permisos")
                        .session(adminSession.httpSession())
                        .cookie(adminSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminTi.getId() + ",\"puedeVer\":true,\"puedeDescargar\":true}"))
                .andExpect(status().isForbidden());

        // Solo accede si el RESPONSABLE_AREA le otorga permiso explícito
        MvcResult permRes = mockMvc.perform(post("/api/documentos/" + docConfCont.getId() + "/permisos")
                        .session(respContSession.httpSession())
                        .cookie(respContSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respContSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminTi.getId() + ",\"puedeVer\":true,\"puedeDescargar\":false}"))
                .andExpect(status().isCreated())
                .andReturn();
        long permId = objectMapper.readTree(permRes.getResponse().getContentAsString()).path("id").asLong();

        mockMvc.perform(get("/api/documentos/" + docConfCont.getId()).session(adminSession.httpSession()))
                .andExpect(status().isOk());

        // Limpiar permiso tras validar
        mockMvc.perform(delete("/api/documentos/" + docConfCont.getId() + "/permisos/" + permId)
                        .session(respContSession.httpSession())
                        .cookie(respContSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", respContSession.xsrfHeader()))
                .andExpect(status().isNoContent());
    }

    @Test
    void escenario13_proteccionDescargaPrevisualizacionYVersiones() throws Exception {
        AuthSession empVenSession = login(empVenConSubida.getUsername(), TEST_PWD);
        AuthSession respContSession = login(respCont.getUsername(), TEST_PWD);

        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/versiones").session(empVenSession.httpSession()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/archivo").session(empVenSession.httpSession()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/archivo")
                        .param("preview", "true")
                        .session(empVenSession.httpSession()))
                .andExpect(status().isForbidden());

        MvcResult versionesRes = mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/versiones")
                        .session(respContSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].numeroVersion").value(1))
                .andReturn();

        // Nunca se exponen rutas físicas ni nombres internos
        String body = versionesRes.getResponse().getContentAsString();
        assertThat(body).doesNotContain("rutaRelativa");
        assertThat(body).doesNotContain("nombreInterno");

        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/archivo")
                        .param("preview", "false")
                        .session(respContSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("archivo-prueba.pdf")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void escenario14_restriccionConsultasOcr() throws Exception {
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);
        AuthSession empVenSession = login(empVenConSubida.getUsername(), TEST_PWD);
        AuthSession respContSession = login(respCont.getUsername(), TEST_PWD);

        // Ni ADMIN_TI ni otro departamento pueden leer el texto OCR de un documento CONFIDENCIAL
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/ocr").session(adminSession.httpSession()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/ocr").session(empVenSession.httpSession()))
                .andExpect(status().isForbidden());

        // RESPONSABLE_AREA autorizado sí accede al OCR
        mockMvc.perform(get("/api/documentos/" + docConfCont.getId() + "/ocr").session(respContSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("COMPLETADO"))
                .andExpect(jsonPath("$.textoExtraido").value("Contenido confidencial financiero de contabilidad"));
    }

    @Test
    void escenario15_auditoriaDeAccesosSinSecretos() throws Exception {
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);

        mockMvc.perform(get("/api/auditoria").param("size", "50").session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[*].accion", hasItem("LOGIN_EXITOSO")));

        List<Auditoria> recientes = auditoriaRepository.findAll().stream()
                .filter(a -> a.getDetalles() != null)
                .toList();
        for (Auditoria a : recientes) {
            assertThat(a.getDetalles()).doesNotContain(TEST_PWD);
            assertThat(a.getDetalles()).doesNotContain("JSESSIONID");
            assertThat(a.getDetalles()).doesNotContain("XSRF-TOKEN");
        }
    }

    private AuthSession login(String username, String password) throws Exception {
        MockHttpSession session = new MockHttpSession();
        CsrfContext csrf = obtenerCsrf(session);

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .session(session)
                        .cookie(csrf.xsrfCookie())
                        .header("X-XSRF-TOKEN", csrf.cookieValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(username, password)))
                .andExpect(status().isOk())
                .andReturn();

        Cookie updatedXsrf = result.getResponse().getCookie("XSRF-TOKEN");
        Cookie activeCookie = updatedXsrf != null ? updatedXsrf : csrf.xsrfCookie();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new AuthSession(session, activeCookie, activeCookie.getValue(), body);
    }

    private CsrfContext obtenerCsrf(MockHttpSession session) throws Exception {
        var req = get("/api/auth/csrf");
        if (session != null) {
            req.session(session);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().isOk()).andReturn();
        Cookie xsrfCookie = res.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrfCookie).isNotNull();
        return new CsrfContext(xsrfCookie, xsrfCookie.getValue());
    }

    private Usuario crearUsuario(
            String username,
            Departamento depto,
            Rol rol,
            boolean puedeSubir,
            boolean activo,
            boolean requiereCambioPwd
    ) {
        Usuario u = usuarioRepository.save(Usuario.builder()
                .username(username)
                .email(username + "@tecnofilm.local")
                .passwordHash(passwordEncoder.encode(TEST_PWD))
                .nombres("Usuario")
                .apellidos("Prueba")
                .departamento(depto)
                .roles(Set.of(rol))
                .puedeSubirDocumentos(puedeSubir)
                .activo(activo)
                .requiereCambioPassword(requiereCambioPwd)
                .build());
        createdUserIds.add(u.getId());
        return u;
    }

    private Documento crearDocumentoConVersionYOcr(
            String codigo,
            String nombre,
            Departamento depto,
            Usuario registrador,
            NivelConfidencialidad nivel,
            String textoOcr
    ) throws Exception {
        Documento doc = documentoRepository.save(Documento.builder()
                .codigo(codigo)
                .nombre(nombre)
                .categoria(catFact)
                .departamento(depto)
                .fechaDocumento(LocalDate.of(2026, 11, 26))
                .nivelConfidencialidad(nivel)
                .estado(EstadoDocumento.ACTIVO)
                .origenRegistro(OrigenRegistro.NUEVO_DOCUMENTO)
                .conservarOriginalFisico(false)
                .versionActual(1)
                .registradoPor(registrador)
                .build());
        createdDocIds.add(doc.getId());

        String internalUuid = UUID.randomUUID().toString();
        byte[] pdfBytes = ("%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%" + codigo + "\ntrailer\n<<>>\n%%EOF\n")
                .getBytes(StandardCharsets.UTF_8);
        String rutaRelativa = "2026/11/" + internalUuid + ".pdf";
        Path physicalPath = TEMP_ROOT.resolve("repo").resolve(rutaRelativa);
        Files.createDirectories(physicalPath.getParent());
        Files.write(physicalPath, pdfBytes);

        String sha256 = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(pdfBytes));

        DocumentoVersion version = versionRepository.save(DocumentoVersion.builder()
                .documento(doc)
                .numeroVersion(1)
                .nombreOriginal("archivo-prueba.pdf")
                .nombreInterno(internalUuid + ".pdf")
                .rutaRelativa(rutaRelativa)
                .tipoMime("application/pdf")
                .extension("pdf")
                .tamanoBytes((long) pdfBytes.length)
                .sha256(sha256)
                .esActual(true)
                .estadoAntivirus(EstadoAntivirus.NO_ESCANEADO)
                .subidoPor(registrador)
                .build());

        ocrRepository.save(OcrResultado.builder()
                .documento(doc)
                .version(version)
                .estado(EstadoOcr.COMPLETADO)
                .metodoExtraccion(MetodoExtraccionOcr.TEXTO_NATIVO)
                .textoExtraido(textoOcr)
                .idioma("spa")
                .paginasProcesadas(1)
                .confianzaPromedio(new BigDecimal("98.50"))
                .completadoEn(LocalDateTime.now())
                .build());

        return doc;
    }

    private String loginJson(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    private String crearDocumentoJson(String nombre, Long departamentoId, String nivel) {
        return """
                {
                  "nombre": "%s",
                  "categoriaId": %d,
                  "departamentoId": %d,
                  "fechaDocumento": "2026-11-26",
                  "nivelConfidencialidad": "%s",
                  "origenRegistro": "NUEVO_DOCUMENTO"
                }
                """.formatted(nombre, catFact.getId(), departamentoId, nivel);
    }

    private record CsrfContext(Cookie xsrfCookie, String cookieValue) {
    }

    private record AuthSession(
            MockHttpSession httpSession,
            Cookie xsrfCookie,
            String xsrfHeader,
            JsonNode loginBody
    ) {
    }
}
