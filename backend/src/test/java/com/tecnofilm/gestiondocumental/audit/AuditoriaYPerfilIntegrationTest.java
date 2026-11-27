package com.tecnofilm.gestiondocumental.audit;

import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.LoginRateLimiterService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuditoriaYPerfilIntegrationTest {

    private static final String TEST_PWD = "AuditPerfil#2026!";
    private static final Path TEMP_ROOT = crearDirTemporal();

    @DynamicPropertySource
    static void configureProps(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
        registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
    }

    private static Path crearDirTemporal() {
        try {
            return Files.createTempDirectory("tecnofilm-audit-test-");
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
    private RolRepository rolRepository;

    @Autowired
    private AuditoriaRepository auditoriaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();

    private String suffix;
    private Usuario adminTi;
    private Usuario respArea;
    private Usuario empleadoAuditoria;
    private Usuario empleadoRestringido;
    private Usuario empleadoVoluntario;

    private LocalDate fechaAyer;
    private LocalDate fechaHoy;
    private Auditoria auditAyer;
    private Auditoria auditHoy1;
    private Auditoria auditHoy2;
    private Auditoria auditHoy3;
    private Auditoria auditAdminHoy;

    @BeforeAll
    void setupFixtures() {
        suffix = String.valueOf(System.currentTimeMillis());

        Departamento deptoSis = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "SIS".equals(d.getCodigo())).findFirst().orElseThrow();
        Departamento deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "CONT".equals(d.getCodigo())).findFirst().orElseThrow();
        Departamento deptoVen = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "VEN".equals(d.getCodigo())).findFirst().orElseThrow();

        Rol rolAdmin = rolRepository.findByNombre("ADMIN_TI").orElseThrow();
        Rol rolResp = rolRepository.findByNombre("RESPONSABLE_AREA").orElseThrow();
        Rol rolEmp = rolRepository.findByNombre("EMPLEADO").orElseThrow();

        adminTi = crearUsuario("aud.admin." + suffix, deptoSis, rolAdmin);
        respArea = crearUsuario("aud.resp." + suffix, deptoCont, rolResp);
        empleadoAuditoria = crearUsuario("aud.sujeto." + suffix, deptoVen, rolEmp);
        empleadoRestringido = crearUsuario("aud.rest." + suffix, deptoVen, rolEmp);
        empleadoVoluntario = crearUsuario("aud.perfil." + suffix, deptoVen, rolEmp);

        LocalDateTime ahora = LocalDateTime.now();
        fechaHoy = ahora.toLocalDate();
        fechaAyer = fechaHoy.minusDays(2);

        auditAyer = crearAuditoria(
                empleadoAuditoria,
                AuditAction.LOGIN_EXITOSO,
                "USUARIO",
                empleadoAuditoria.getId(),
                fechaAyer.atTime(12, 0),
                "{\"origen\":\"AYER_" + suffix + "\"}"
        );
        auditHoy1 = crearAuditoria(
                empleadoAuditoria,
                AuditAction.VISUALIZACION_DOCUMENTO,
                "DOCUMENTO",
                101L,
                ahora.minusSeconds(20),
                "{\"codigo\":\"DOC-AUD-1-" + suffix + "\"}"
        );
        auditHoy2 = crearAuditoria(
                empleadoAuditoria,
                AuditAction.DESCARGA_DOCUMENTO,
                "DOCUMENTO_VERSION",
                102L,
                ahora.minusSeconds(15),
                "{\"codigo\":\"DOC-AUD-2-" + suffix + "\"}"
        );
        auditHoy3 = crearAuditoria(
                empleadoAuditoria,
                AuditAction.VISUALIZACION_DOCUMENTO,
                "DOCUMENTO",
                103L,
                ahora.minusSeconds(10),
                "{\"codigo\":\"DOC-AUD-3-" + suffix + "\"}"
        );
        auditAdminHoy = crearAuditoria(
                adminTi,
                AuditAction.VISUALIZACION_DOCUMENTO,
                "DOCUMENTO",
                104L,
                ahora.minusSeconds(5),
                "{\"codigo\":\"DOC-ADMIN-" + suffix + "\"}"
        );
    }

    @AfterAll
    void cleanupFixtures() {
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
    void consultaAuditoriaYFiltrosCombinables_usuarioAccionFechasYPaginacion() throws Exception {
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);

        // Consulta general paginada y sin secretos
        MvcResult generalRes = mockMvc.perform(get("/api/auditoria")
                        .param("page", "0")
                        .param("size", "20")
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.size").value(20))
                .andReturn();
        String generalBody = generalRes.getResponse().getContentAsString();
        assertThat(generalBody).doesNotContain(TEST_PWD);
        assertThat(generalBody).doesNotContain("passwordHash");
        assertThat(generalBody).doesNotContain("JSESSIONID");

        // Filtro por usuarioId
        mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", empleadoAuditoria.getId().toString())
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[*].usuarioId", everyItem(is(empleadoAuditoria.getId().intValue()))));

        // Filtro por acción (incluye otros usuarios que comparten esa acción)
        MvcResult accionRes = mockMvc.perform(get("/api/auditoria")
                        .param("accion", "visualizacion_documento")
                        .param("size", "50")
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].accion", everyItem(is("VISUALIZACION_DOCUMENTO"))))
                .andReturn();
        JsonNode accionContent = objectMapper.readTree(accionRes.getResponse().getContentAsString()).path("content");
        List<Long> accionIds = extraerIds(accionContent);
        assertThat(accionIds).contains(auditHoy1.getId(), auditHoy3.getId(), auditAdminHoy.getId());
        assertThat(accionIds).doesNotContain(auditAyer.getId(), auditHoy2.getId());

        // Filtro por rango de fechas (día actual excluye auditAyer)
        MvcResult rangoHoyRes = mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", empleadoAuditoria.getId().toString())
                        .param("fechaDesde", fechaHoy.toString())
                        .param("fechaHasta", fechaHoy.toString())
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andReturn();
        List<Long> idsHoy = extraerIds(objectMapper.readTree(rangoHoyRes.getResponse().getContentAsString()).path("content"));
        assertThat(idsHoy).containsExactly(auditHoy3.getId(), auditHoy2.getId(), auditHoy1.getId());

        // Filtro por fecha pasada (solo auditAyer)
        mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", empleadoAuditoria.getId().toString())
                        .param("fechaDesde", fechaAyer.toString())
                        .param("fechaHasta", fechaAyer.toString())
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(auditAyer.getId()));

        // Filtro combinado usuarioId + accion + fechas
        mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", empleadoAuditoria.getId().toString())
                        .param("accion", "VISUALIZACION_DOCUMENTO")
                        .param("fechaDesde", fechaHoy.toString())
                        .param("fechaHasta", fechaHoy.toString())
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(auditHoy3.getId()))
                .andExpect(jsonPath("$.content[1].id").value(auditHoy1.getId()));

        // Paginación sobre el subconjunto determinístico de empleadoAuditoria (4 elementos en páginas de 2)
        MvcResult page0Res = mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", empleadoAuditoria.getId().toString())
                        .param("page", "0")
                        .param("size", "2")
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andReturn();
        MvcResult page1Res = mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", empleadoAuditoria.getId().toString())
                        .param("page", "1")
                        .param("size", "2")
                        .session(adminSession.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andReturn();

        List<Long> page0Ids = extraerIds(objectMapper.readTree(page0Res.getResponse().getContentAsString()).path("content"));
        List<Long> page1Ids = extraerIds(objectMapper.readTree(page1Res.getResponse().getContentAsString()).path("content"));
        assertThat(page0Ids).containsExactly(auditHoy3.getId(), auditHoy2.getId());
        assertThat(page1Ids).containsExactly(auditHoy1.getId(), auditAyer.getId());
        assertThat(page0Ids).doesNotContainAnyElementsOf(page1Ids);
    }

    @Test
    void validacionParametrosAuditoria_rechazaValoresInvalidosCon400() throws Exception {
        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);

        mockMvc.perform(get("/api/auditoria")
                        .param("accion", "ACCION_INEXISTENTE")
                        .session(adminSession.httpSession()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/auditoria")
                        .param("fechaDesde", fechaHoy.toString())
                        .param("fechaHasta", fechaAyer.toString())
                        .session(adminSession.httpSession()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/auditoria")
                        .param("usuarioId", "0")
                        .session(adminSession.httpSession()))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/auditoria")
                        .param("sort", "usuario.passwordHash,asc")
                        .session(adminSession.httpSession()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void restriccionAuditoria_soloAdminTiYOperacionesMutantesRechazadas() throws Exception {
        mockMvc.perform(get("/api/auditoria"))
                .andExpect(status().isUnauthorized());

        AuthSession respSession = login(respArea.getUsername(), TEST_PWD);
        mockMvc.perform(get("/api/auditoria").session(respSession.httpSession()))
                .andExpect(status().isForbidden());

        AuthSession empSession = login(empleadoRestringido.getUsername(), TEST_PWD);
        mockMvc.perform(get("/api/auditoria").session(empSession.httpSession()))
                .andExpect(status().isForbidden());

        AuthSession adminSession = login(adminTi.getUsername(), TEST_PWD);
        mockMvc.perform(post("/api/auditoria")
                        .session(adminSession.httpSession())
                        .cookie(adminSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(put("/api/auditoria")
                        .session(adminSession.httpSession())
                        .cookie(adminSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(delete("/api/auditoria")
                        .session(adminSession.httpSession())
                        .cookie(adminSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", adminSession.xsrfHeader()))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(put("/api/auditoria/" + auditAyer.getId())
                        .session(adminSession.httpSession())
                        .cookie(adminSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/auditoria/" + auditAyer.getId())
                        .session(adminSession.httpSession())
                        .cookie(adminSession.xsrfCookie())
                        .header("X-XSRF-TOKEN", adminSession.xsrfHeader()))
                .andExpect(status().isNotFound());
    }

    @Test
    void inmutabilidadAuditoriaEnMariaDb_triggersBloqueanUpdateYDelete() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE auditoria SET accion = ? WHERE id = ?",
                "LOGOUT",
                auditAyer.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("inmutables");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM auditoria WHERE id = ?",
                auditAyer.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("inmutables");
    }

    @Test
    void perfilYCambioVoluntarioDeContrasena_validacionesRotacionYPersistenciaSesion() throws Exception {
        AuthSession session = login(empleadoVoluntario.getUsername(), TEST_PWD);
        String initialSessionId = session.httpSession().getId();

        // Consulta de perfil propio sin secretos
        MvcResult meRes = mockMvc.perform(get("/api/auth/me").session(session.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(empleadoVoluntario.getUsername()))
                .andExpect(jsonPath("$.nombres").value("Usuario"))
                .andExpect(jsonPath("$.apellidos").value("Auditoria"))
                .andExpect(jsonPath("$.departamentoCodigo").value("VEN"))
                .andExpect(jsonPath("$.roles[0]").value("EMPLEADO"))
                .andExpect(jsonPath("$.requiereCambioPassword").value(false))
                .andReturn();
        String meBody = meRes.getResponse().getContentAsString();
        assertThat(meBody).doesNotContain("passwordHash");
        assertThat(meBody).doesNotContain("\"password\"");

        // Contraseña actual incorrecta -> 400
        mockMvc.perform(post("/api/auth/change-password")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passwordActual\":\"Incorrecta#1!\",\"passwordNueva\":\"NuevaFuerte#2026!\"}"))
                .andExpect(status().isBadRequest());

        // Nueva contraseña igual a la actual -> 400
        mockMvc.perform(post("/api/auth/change-password")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passwordActual\":\"" + TEST_PWD + "\",\"passwordNueva\":\"" + TEST_PWD + "\"}"))
                .andExpect(status().isBadRequest());

        // Contraseña débil -> 400
        mockMvc.perform(post("/api/auth/change-password")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passwordActual\":\"" + TEST_PWD + "\",\"passwordNueva\":\"debil\"}"))
                .andExpect(status().isBadRequest());

        // Cambio voluntario válido -> 204 + rotación JSESSIONID + sesión activa
        String nuevaPassword = "Voluntaria#2026!";
        mockMvc.perform(post("/api/auth/change-password")
                        .session(session.httpSession())
                        .cookie(session.xsrfCookie())
                        .header("X-XSRF-TOKEN", session.xsrfHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passwordActual\":\"" + TEST_PWD + "\",\"passwordNueva\":\"" + nuevaPassword + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(session.httpSession().getId()).isNotEqualTo(initialSessionId);

        mockMvc.perform(get("/api/auth/me").session(session.httpSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(empleadoVoluntario.getUsername()))
                .andExpect(jsonPath("$.requiereCambioPassword").value(false));

        mockMvc.perform(get("/api/documentos").session(session.httpSession()))
                .andExpect(status().isOk());

        // Evento de auditoría CAMBIO_PASSWORD voluntario sin contraseña en texto plano
        List<Auditoria> cambios = auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.CAMBIO_PASSWORD.name());
        assertThat(cambios).anySatisfy(ev -> {
            assertThat(ev.getUsuario()).isNotNull();
            assertThat(ev.getUsuario().getId()).isEqualTo(empleadoVoluntario.getId());
            assertThat(ev.getDetalles()).contains("\"VOLUNTARIO\"");
            assertThat(ev.getDetalles()).doesNotContain(nuevaPassword);
            assertThat(ev.getDetalles()).doesNotContain(TEST_PWD);
        });

        // Contraseña anterior ya no autentica; nueva sí autentica
        MockHttpSession nuevoLoginSession = new MockHttpSession();
        CsrfContext csrf = obtenerCsrf(nuevoLoginSession);
        mockMvc.perform(post("/api/auth/login")
                        .session(nuevoLoginSession)
                        .cookie(csrf.xsrfCookie())
                        .header("X-XSRF-TOKEN", csrf.cookieValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + empleadoVoluntario.getUsername() + "\",\"password\":\"" + TEST_PWD + "\"}"))
                .andExpect(status().isUnauthorized());

        login(empleadoVoluntario.getUsername(), nuevaPassword);
    }

    private List<Long> extraerIds(JsonNode content) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode node : content) {
            ids.add(node.path("id").asLong());
        }
        return ids;
    }

    private AuthSession login(String username, String password) throws Exception {
        MockHttpSession session = new MockHttpSession();
        CsrfContext csrf = obtenerCsrf(session);

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .session(session)
                        .cookie(csrf.xsrfCookie())
                        .header("X-XSRF-TOKEN", csrf.cookieValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie updatedXsrf = result.getResponse().getCookie("XSRF-TOKEN");
        Cookie activeCookie = updatedXsrf != null ? updatedXsrf : csrf.xsrfCookie();
        return new AuthSession(session, activeCookie, activeCookie.getValue());
    }

    private CsrfContext obtenerCsrf(MockHttpSession session) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk())
                .andReturn();
        Cookie xsrfCookie = res.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrfCookie).isNotNull();
        return new CsrfContext(xsrfCookie, xsrfCookie.getValue());
    }

    private Usuario crearUsuario(String username, Departamento depto, Rol rol) {
        Usuario u = usuarioRepository.save(Usuario.builder()
                .username(username)
                .email(username + "@tecnofilm.local")
                .passwordHash(passwordEncoder.encode(TEST_PWD))
                .nombres("Usuario")
                .apellidos("Auditoria")
                .departamento(depto)
                .roles(Set.of(rol))
                .puedeSubirDocumentos(true)
                .activo(true)
                .requiereCambioPassword(false)
                .build());
        createdUserIds.add(u.getId());
        return u;
    }

    private Auditoria crearAuditoria(
            Usuario usuario,
            AuditAction accion,
            String entidad,
            Long entidadId,
            LocalDateTime fechaEvento,
            String detalles
    ) {
        return auditoriaRepository.save(Auditoria.builder()
                .usuario(usuario)
                .usernameIntento(usuario.getUsername())
                .accion(accion.name())
                .entidadAfectada(entidad)
                .entidadId(entidadId)
                .ipOrigen("127.0.0.1")
                .userAgent("IntegrationTest")
                .detalles(detalles)
                .fechaEvento(fechaEvento)
                .build());
    }

    private record CsrfContext(Cookie xsrfCookie, String cookieValue) {
    }

    private record AuthSession(MockHttpSession httpSession, Cookie xsrfCookie, String xsrfHeader) {
    }
}
