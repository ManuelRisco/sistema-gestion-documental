package com.tecnofilm.gestiondocumental.dashboard;

import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardAgrupacionItem;
import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardResumenResponse;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.DocumentoPermiso;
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
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoVersionRepository;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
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
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DashboardIntegrationTest {

    private static final String TEST_PWD = "Dashboard#2026!";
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
            return Files.createTempDirectory("tecnofilm-dash-test-");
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

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdDocIds = new ArrayList<>();

    private String suffix;
    private Departamento deptoSis;
    private Departamento deptoCont;
    private Departamento deptoVen;
    private CategoriaDocumento catPrimaria;
    private CategoriaDocumento catSecundaria;

    private Usuario adminTi;
    private Usuario respCont;
    private Usuario empVen;
    private Usuario empCambioPwd;

    private DashboardResumenResponse baseAdmin;
    private DashboardResumenResponse baseResp;
    private DashboardResumenResponse baseEmp;

    private Documento docPublico;
    private Documento docDeptoCont;
    private Documento docConfCont;
    private Documento docRestringido;
    private Documento docEliminado;

    @BeforeAll
    void setupFixtures() throws Exception {
        suffix = String.valueOf(System.currentTimeMillis());

        deptoSis = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "SIS".equals(d.getCodigo())).findFirst().orElseThrow();
        deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "CONT".equals(d.getCodigo())).findFirst().orElseThrow();
        deptoVen = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "VEN".equals(d.getCodigo())).findFirst().orElseThrow();

        List<CategoriaDocumento> categorias = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc();
        assertThat(categorias).hasSizeGreaterThanOrEqualTo(2);
        catPrimaria = categorias.get(0);
        catSecundaria = categorias.get(1);

        Rol rolAdmin = rolRepository.findByNombre("ADMIN_TI").orElseThrow();
        Rol rolResp = rolRepository.findByNombre("RESPONSABLE_AREA").orElseThrow();
        Rol rolEmp = rolRepository.findByNombre("EMPLEADO").orElseThrow();

        adminTi = crearUsuario("dash.admin." + suffix, deptoSis, rolAdmin, false);
        respCont = crearUsuario("dash.resp.cont." + suffix, deptoCont, rolResp, false);
        empVen = crearUsuario("dash.emp.ven." + suffix, deptoVen, rolEmp, false);
        empCambioPwd = crearUsuario("dash.pwd." + suffix, deptoVen, rolEmp, true);

        rateLimiterService.clearAll();
        baseAdmin = obtenerResumen(adminTi.getUsername());
        baseResp = obtenerResumen(respCont.getUsername());
        baseEmp = obtenerResumen(empVen.getUsername());

        LocalDateTime baseCreadoEn = LocalDateTime.now().plusMinutes(1);

        // 1. Documento público interno en Ventas / catPrimaria (1000 bytes, OCR COMPLETADO)
        docPublico = crearDocumentoConVersiones(
                "DOC-DASH-PUB-" + suffix,
                "Política General " + suffix,
                deptoVen,
                catPrimaria,
                adminTi,
                NivelConfidencialidad.PUBLICO_INTERNO,
                EstadoDocumento.ACTIVO,
                baseCreadoEn.plusSeconds(10),
                new long[]{1000L},
                EstadoOcr.COMPLETADO
        );

        // 2. Documento departamental Contabilidad / catPrimaria con 2 versiones (2000 + 500 = 2500 bytes, OCR PENDIENTE)
        docDeptoCont = crearDocumentoConVersiones(
                "DOC-DASH-DEP-" + suffix,
                "Balance Mensual " + suffix,
                deptoCont,
                catPrimaria,
                respCont,
                NivelConfidencialidad.DEPARTAMENTAL,
                EstadoDocumento.ACTIVO,
                baseCreadoEn.plusSeconds(20),
                new long[]{2000L, 500L},
                EstadoOcr.PENDIENTE
        );

        // 3. Documento confidencial Contabilidad / catSecundaria (4000 bytes, OCR ERROR) -> oculto para ADMIN_TI y EMPLEADO
        docConfCont = crearDocumentoConVersiones(
                "DOC-DASH-CONF-" + suffix,
                "Planilla Confidencial " + suffix,
                deptoCont,
                catSecundaria,
                respCont,
                NivelConfidencialidad.CONFIDENCIAL,
                EstadoDocumento.ACTIVO,
                baseCreadoEn.plusSeconds(30),
                new long[]{4000L},
                EstadoOcr.ERROR
        );

        // 4. Documento restringido Ventas / catSecundaria (8000 bytes, OCR PROCESANDO) -> oculto para todos sin permiso
        docRestringido = crearDocumentoConVersiones(
                "DOC-DASH-REST-" + suffix,
                "Contrato Restringido " + suffix,
                deptoVen,
                catSecundaria,
                adminTi,
                NivelConfidencialidad.RESTRINGIDO,
                EstadoDocumento.ACTIVO,
                baseCreadoEn.plusSeconds(40),
                new long[]{8000L},
                EstadoOcr.PROCESANDO
        );

        // 5. Documento eliminado (9999 bytes, OCR COMPLETADO) -> nunca debe contabilizarse
        docEliminado = crearDocumentoConVersiones(
                "DOC-DASH-DEL-" + suffix,
                "Documento Eliminado " + suffix,
                deptoVen,
                catPrimaria,
                adminTi,
                NivelConfidencialidad.PUBLICO_INTERNO,
                EstadoDocumento.ELIMINADO,
                baseCreadoEn.plusSeconds(50),
                new long[]{9999L},
                EstadoOcr.COMPLETADO
        );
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
    void proteccionEndpoint_anonimo401YCambioPasswordObligatorio403() throws Exception {
        mockMvc.perform(get("/api/dashboard/resumen"))
                .andExpect(status().isUnauthorized());

        MockHttpSession sessionPwd = login(empCambioPwd.getUsername());
        mockMvc.perform(get("/api/dashboard/resumen").session(sessionPwd))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("cambiar su contraseña inicial")));
    }

    @Test
    void adminTi_resumenConAgrupacionesAlmacenamientoOcrYEstadoTecnicoSinRevelarConfidenciales() throws Exception {
        MockHttpSession session = login(adminTi.getUsername());

        // ADMIN_TI solo ve docPublico (1000 B, COMPLETADO) y docDeptoCont (2500 B, PENDIENTE) = +2 docs, +3500 B
        MvcResult result = mockMvc.perform(get("/api/dashboard/resumen").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ocrTecnico.enabled").isBoolean())
                .andExpect(jsonPath("$.ocrTecnico.idiomaConfigurado").value("spa"))
                .andExpect(jsonPath("$.documentosRecientes[0].codigo").value(docDeptoCont.getCodigo()))
                .andExpect(jsonPath("$.documentosRecientes[1].codigo").value(docPublico.getCodigo()))
                .andExpect(jsonPath("$.documentosRecientes[*].codigo", not(hasItem(docConfCont.getCodigo()))))
                .andExpect(jsonPath("$.documentosRecientes[*].codigo", not(hasItem(docRestringido.getCodigo()))))
                .andExpect(jsonPath("$.documentosRecientes[*].codigo", not(hasItem(docEliminado.getCodigo()))))
                .andReturn();

        DashboardResumenResponse actual = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                DashboardResumenResponse.class
        );
        assertThat(actual.totalDocumentos()).isEqualTo(baseAdmin.totalDocumentos() + 2);
        assertThat(actual.almacenamientoBytes()).isEqualTo(baseAdmin.almacenamientoBytes() + 3500L);
        assertThat(actual.ocr().completados()).isEqualTo(baseAdmin.ocr().completados() + 1);
        assertThat(actual.ocr().pendientes()).isEqualTo(baseAdmin.ocr().pendientes() + 1);
        assertThat(actual.ocr().procesando()).isEqualTo(baseAdmin.ocr().procesando());
        assertThat(actual.ocr().errores()).isEqualTo(baseAdmin.ocr().errores());
        assertThat(totalPorCodigo(actual.porDepartamento(), "CONT"))
                .isEqualTo(totalPorCodigo(baseAdmin.porDepartamento(), "CONT") + 1);
        assertThat(totalPorCodigo(actual.porDepartamento(), "VEN"))
                .isEqualTo(totalPorCodigo(baseAdmin.porDepartamento(), "VEN") + 1);
        assertThat(totalPorCodigo(actual.porCategoria(), catPrimaria.getCodigo()))
                .isEqualTo(totalPorCodigo(baseAdmin.porCategoria(), catPrimaria.getCodigo()) + 2);
        assertThat(totalPorCodigo(actual.porCategoria(), catSecundaria.getCodigo()))
                .isEqualTo(totalPorCodigo(baseAdmin.porCategoria(), catSecundaria.getCodigo()));
        assertThat(actual.documentosRecientes()).hasSize(Math.min(8, (int) actual.totalDocumentos()));
    }

    @Test
    void responsableArea_veConfidencialPropioPeroNoOcrTecnicoNiRestringidosAjenos() throws Exception {
        MockHttpSession session = login(respCont.getUsername());

        // respCont ve docPublico (1000 B, COMPLETADO), docDeptoCont (2500 B, PENDIENTE) y docConfCont (4000 B, ERROR)
        MvcResult result = mockMvc.perform(get("/api/dashboard/resumen").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ocrTecnico").value(nullValue()))
                .andExpect(jsonPath("$.documentosRecientes[0].codigo").value(docConfCont.getCodigo()))
                .andExpect(jsonPath("$.documentosRecientes[*].codigo", not(hasItem(docRestringido.getCodigo()))))
                .andExpect(jsonPath("$.documentosRecientes[*].codigo", not(hasItem(docEliminado.getCodigo()))))
                .andReturn();

        DashboardResumenResponse actual = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                DashboardResumenResponse.class
        );
        assertThat(actual.totalDocumentos()).isEqualTo(baseResp.totalDocumentos() + 3);
        assertThat(actual.almacenamientoBytes()).isEqualTo(baseResp.almacenamientoBytes() + 7500L);
        assertThat(actual.ocr().completados()).isEqualTo(baseResp.ocr().completados() + 1);
        assertThat(actual.ocr().pendientes()).isEqualTo(baseResp.ocr().pendientes() + 1);
        assertThat(actual.ocr().errores()).isEqualTo(baseResp.ocr().errores() + 1);
        assertThat(actual.ocr().procesando()).isEqualTo(baseResp.ocr().procesando());
        assertThat(totalPorCodigo(actual.porDepartamento(), "CONT"))
                .isEqualTo(totalPorCodigo(baseResp.porDepartamento(), "CONT") + 2);
        assertThat(totalPorCodigo(actual.porDepartamento(), "VEN"))
                .isEqualTo(totalPorCodigo(baseResp.porDepartamento(), "VEN") + 1);
    }

    @Test
    void empleado_sinPermisoNoVeRestringidosYConPermisoExplícitoSeActualizanEstadisticas() throws Exception {
        MockHttpSession session = login(empVen.getUsername());

        // Antes del permiso explícito: empVen solo ve docPublico (+1000 B)
        MvcResult antesResult = mockMvc.perform(get("/api/dashboard/resumen").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ocrTecnico").value(nullValue()))
                .andExpect(jsonPath("$.documentosRecientes[0].codigo").value(docPublico.getCodigo()))
                .andExpect(jsonPath("$.documentosRecientes[*].codigo", not(hasItem(docRestringido.getCodigo()))))
                .andReturn();

        DashboardResumenResponse antes = objectMapper.readValue(
                antesResult.getResponse().getContentAsString(),
                DashboardResumenResponse.class
        );
        assertThat(antes.totalDocumentos()).isEqualTo(baseEmp.totalDocumentos() + 1);
        assertThat(antes.almacenamientoBytes()).isEqualTo(baseEmp.almacenamientoBytes() + 1000L);
        assertThat(antes.documentosRecientes()).hasSize(Math.min(8, (int) antes.totalDocumentos()));

        DocumentoPermiso permiso = permisoRepository.save(DocumentoPermiso.builder()
                .documento(docRestringido)
                .usuario(empVen)
                .puedeVer(true)
                .puedeDescargar(true)
                .puedeEditar(false)
                .motivo("Acceso puntual para prueba de dashboard")
                .otorgadoPor(adminTi)
                .activo(true)
                .build());

        try {
            // Tras permiso explícito sobre docRestringido (+8000 B, PROCESANDO):
            MvcResult despuesResult = mockMvc.perform(get("/api/dashboard/resumen").session(session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.documentosRecientes[0].codigo").value(docRestringido.getCodigo()))
                    .andExpect(jsonPath("$.documentosRecientes[1].codigo").value(docPublico.getCodigo()))
                    .andReturn();

            DashboardResumenResponse despues = objectMapper.readValue(
                    despuesResult.getResponse().getContentAsString(),
                    DashboardResumenResponse.class
            );
            assertThat(despues.totalDocumentos()).isEqualTo(baseEmp.totalDocumentos() + 2);
            assertThat(despues.almacenamientoBytes()).isEqualTo(baseEmp.almacenamientoBytes() + 9000L);
            assertThat(despues.ocr().completados()).isEqualTo(baseEmp.ocr().completados() + 1);
            assertThat(despues.ocr().procesando()).isEqualTo(baseEmp.ocr().procesando() + 1);
            assertThat(totalPorCodigo(despues.porCategoria(), catPrimaria.getCodigo()))
                    .isEqualTo(totalPorCodigo(baseEmp.porCategoria(), catPrimaria.getCodigo()) + 1);
            assertThat(totalPorCodigo(despues.porCategoria(), catSecundaria.getCodigo()))
                    .isEqualTo(totalPorCodigo(baseEmp.porCategoria(), catSecundaria.getCodigo()) + 1);
        } finally {
            permiso.setActivo(false);
            permisoRepository.save(permiso);
        }
    }

    private DashboardResumenResponse obtenerResumen(String username) throws Exception {
        MockHttpSession session = login(username);
        MvcResult result = mockMvc.perform(get("/api/dashboard/resumen").session(session))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(
                result.getResponse().getContentAsString(),
                DashboardResumenResponse.class
        );
    }

    private long totalPorCodigo(List<DashboardAgrupacionItem> items, String codigo) {
        return items.stream()
                .filter(item -> codigo.equals(item.codigo()))
                .mapToLong(DashboardAgrupacionItem::total)
                .findFirst()
                .orElse(0L);
    }

    private MockHttpSession login(String username) throws Exception {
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
        return (MockHttpSession) loginResult.getRequest().getSession(false);
    }

    private Usuario crearUsuario(
            String username,
            Departamento depto,
            Rol rol,
            boolean requiereCambioPwd
    ) {
        Usuario u = usuarioRepository.save(Usuario.builder()
                .username(username)
                .email(username + "@tecnofilm.local")
                .passwordHash(passwordEncoder.encode(TEST_PWD))
                .nombres("Usuario")
                .apellidos("Dashboard")
                .departamento(depto)
                .roles(Set.of(rol))
                .puedeSubirDocumentos(true)
                .activo(true)
                .requiereCambioPassword(requiereCambioPwd)
                .build());
        createdUserIds.add(u.getId());
        return u;
    }

    private Documento crearDocumentoConVersiones(
            String codigo,
            String nombre,
            Departamento depto,
            CategoriaDocumento categoria,
            Usuario registrador,
            NivelConfidencialidad nivel,
            EstadoDocumento estado,
            LocalDateTime creadoEn,
            long[] tamanosVersiones,
            EstadoOcr estadoOcrUltimaVersion
    ) throws Exception {
        Documento doc = documentoRepository.save(Documento.builder()
                .codigo(codigo)
                .nombre(nombre)
                .categoria(categoria)
                .departamento(depto)
                .fechaDocumento(LocalDate.of(2026, 11, 26))
                .nivelConfidencialidad(nivel)
                .estado(estado)
                .origenRegistro(OrigenRegistro.NUEVO_DOCUMENTO)
                .conservarOriginalFisico(false)
                .versionActual(tamanosVersiones.length)
                .registradoPor(registrador)
                .creadoEn(creadoEn)
                .eliminadoEn(estado == EstadoDocumento.ELIMINADO ? LocalDateTime.now() : null)
                .build());
        createdDocIds.add(doc.getId());

        DocumentoVersion ultimaVersion = null;
        for (int i = 0; i < tamanosVersiones.length; i++) {
            int numVersion = i + 1;
            boolean esActual = (numVersion == tamanosVersiones.length);
            String uuid = UUID.randomUUID().toString();
            byte[] payload = (codigo + "-v" + numVersion).getBytes(StandardCharsets.UTF_8);
            String sha256 = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(payload));

            ultimaVersion = versionRepository.save(DocumentoVersion.builder()
                    .documento(doc)
                    .numeroVersion(numVersion)
                    .nombreOriginal(codigo + "-v" + numVersion + ".pdf")
                    .nombreInterno(uuid + ".pdf")
                    .rutaRelativa("2026/11/" + uuid + ".pdf")
                    .tipoMime("application/pdf")
                    .extension("pdf")
                    .tamanoBytes(tamanosVersiones[i])
                    .sha256(sha256)
                    .esActual(esActual)
                    .estadoAntivirus(EstadoAntivirus.NO_ESCANEADO)
                    .subidoPor(registrador)
                    .build());
        }

        if (ultimaVersion != null) {
            ocrRepository.save(OcrResultado.builder()
                    .documento(doc)
                    .version(ultimaVersion)
                    .estado(estadoOcrUltimaVersion)
                    .metodoExtraccion(estadoOcrUltimaVersion == EstadoOcr.COMPLETADO
                            ? MetodoExtraccionOcr.TEXTO_NATIVO
                            : MetodoExtraccionOcr.NINGUNO)
                    .textoExtraido(estadoOcrUltimaVersion == EstadoOcr.COMPLETADO ? "Texto " + codigo : null)
                    .idioma("spa")
                    .paginasProcesadas(estadoOcrUltimaVersion == EstadoOcr.COMPLETADO ? 1 : 0)
                    .confianzaPromedio(estadoOcrUltimaVersion == EstadoOcr.COMPLETADO ? new BigDecimal("99.00") : null)
                    .completadoEn(estadoOcrUltimaVersion == EstadoOcr.COMPLETADO ? LocalDateTime.now() : null)
                    .build());
        }

        return doc;
    }
}
