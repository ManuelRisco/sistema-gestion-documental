package com.tecnofilm.gestiondocumental.documento;

import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoPermisoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentoDetalleYPermisosIntegrationTest {

        private static final String TEST_PWD = "Detalle76#2026!";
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
                        return Files.createTempDirectory("tecnofilm-doc76-test-");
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
        private DocumentoPermisoRepository permisoRepository;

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

                adminTi = crearUsuario("doc76.admin." + suffix, deptoSis, rolAdmin);
                respCont = crearUsuario("doc76.resp." + suffix, deptoCont, rolResp);
                empVen = crearUsuario("doc76.emp." + suffix, deptoVen, rolEmp);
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
        void detalleEdicionVersionesYArchivado_funcionanConControlDeEstado() throws Exception {
                AuthSession respSession = login(respCont.getUsername());
                byte[] pdfV1 = crearPdfMinimo("Version 1 " + suffix);
                String createMeta = """
                                {
                                  "nombre": "Factura Original %s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "DEPARTAMENTAL"
                                }
                                """.formatted(suffix, catFact.getId(), deptoCont.getId());

                MvcResult created = mockMvc.perform(multipart("/api/documentos")
                                .file(new MockMultipartFile("metadata", "metadata.json",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                createMeta.getBytes(StandardCharsets.UTF_8)))
                                .file(new MockMultipartFile("archivo", "v1.pdf", MediaType.APPLICATION_PDF_VALUE,
                                                pdfV1))
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andReturn();
                Long docId = objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
                createdDocIds.add(docId);

                // Detalle y edición de metadatos (PUT)
                mockMvc.perform(get("/api/documentos/{id}", docId).session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.nombre").value("Factura Original " + suffix));

                String updateBody = """
                                {
                                  "nombre": "Factura Actualizada %s",
                                  "descripcion": "Editada",
                                  "categoriaId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "DEPARTAMENTAL"
                                }
                                """.formatted(suffix, catFact.getId());

                mockMvc.perform(put("/api/documentos/{id}", docId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(updateBody))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.nombre").value("Factura Actualizada " + suffix));

                // Nueva versión inmutable
                byte[] pdfV2 = crearPdfMinimo("Version 2 " + suffix);
                MvcResult ver2Res = mockMvc.perform(multipart("/api/documentos/{id}/versiones", docId)
                                .file(new MockMultipartFile("archivo", "v2.pdf", MediaType.APPLICATION_PDF_VALUE,
                                                pdfV2))
                                .param("comentarioVersion", "Corrección de importe")
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.numeroVersion").value(2))
                                .andExpect(jsonPath("$.esActual").value(true))
                                .andReturn();
                Long v2Id = objectMapper.readTree(ver2Res.getResponse().getContentAsString()).path("id").asLong();

                mockMvc.perform(get("/api/documentos/{id}/versiones", docId).session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(2))
                                .andExpect(jsonPath("$[0].numeroVersion").value(2))
                                .andExpect(jsonPath("$[1].numeroVersion").value(1));

                // Previsualización y descarga de versión
                mockMvc.perform(get("/api/documentos/{id}/versiones/{vid}/archivo", docId, v2Id)
                                .param("preview", "true")
                                .session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Content-Disposition", containsString("inline")));

                mockMvc.perform(get("/api/documentos/{id}/archivo", docId)
                                .param("preview", "false")
                                .session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Content-Disposition", containsString("attachment")));

                // Archivar bloquea edición, desarchivar la habilita nuevamente
                mockMvc.perform(patch("/api/documentos/{id}/archivar", docId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.estado").value("ARCHIVADO"));

                mockMvc.perform(put("/api/documentos/{id}", docId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(updateBody))
                                .andExpect(status().isBadRequest());

                mockMvc.perform(patch("/api/documentos/{id}/desarchivar", docId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.estado").value("ACTIVO"));
        }

        @Test
        void permisosDestinatariosYConfidencial_respetaAutorizacionPorRol() throws Exception {
                AuthSession respSession = login(respCont.getUsername());
                String confMeta = """
                                {
                                  "nombre": "Documento Confidencial %s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "CONFIDENCIAL"
                                }
                                """.formatted(suffix, catFact.getId(), deptoCont.getId());

                MvcResult created = mockMvc.perform(multipart("/api/documentos")
                                .file(new MockMultipartFile("metadata", "metadata.json",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                confMeta.getBytes(StandardCharsets.UTF_8)))
                                .file(new MockMultipartFile("archivo", "conf.pdf", MediaType.APPLICATION_PDF_VALUE,
                                                crearPdfMinimo("Confidencial " + suffix)))
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andReturn();
                Long docId = objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
                createdDocIds.add(docId);

                // ADMIN_TI no accede ni ve destinatarios de documento CONFIDENCIAL sin permiso
                AuthSession adminSession = login(adminTi.getUsername());
                mockMvc.perform(get("/api/documentos/{id}", docId).session(adminSession.httpSession()))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/api/documentos/{id}/permisos/destinatarios-usuarios", docId)
                                .session(adminSession.httpSession()))
                                .andExpect(status().isForbidden());

                // EMPLEADO sin permiso no ve ni administra permisos
                AuthSession empSession = login(empVen.getUsername());
                mockMvc.perform(get("/api/documentos/{id}", docId).session(empSession.httpSession()))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/api/documentos/{id}/permisos", docId).session(empSession.httpSession()))
                                .andExpect(status().isForbidden());

                // RESPONSABLE_AREA lista destinatarios y otorga permiso puntual a empVen (XOR
                // usuarioId)
                mockMvc.perform(get("/api/documentos/{id}/permisos/destinatarios-usuarios", docId)
                                .session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(2)))
                                .andExpect(jsonPath("$[*].id", not(hasItem(respCont.getId().intValue()))));

                String grantPayload = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": false,
                                  "puedeEditar": false,
                                  "motivo": "Revisión puntual"
                                }
                                """.formatted(empVen.getId());

                MvcResult granted = mockMvc.perform(post("/api/documentos/{id}/permisos", docId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(grantPayload))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.usuarioId").value(empVen.getId()))
                                .andReturn();
                Long permisoId = objectMapper.readTree(granted.getResponse().getContentAsString()).path("id").asLong();

                // Con permiso de lectura, empVen ve detalle, pero sigue sin poder descargar ni
                // gestionar permisos
                mockMvc.perform(get("/api/documentos/{id}", docId).session(empSession.httpSession()))
                                .andExpect(status().isOk());
                mockMvc.perform(get("/api/documentos/{id}/archivo", docId)
                                .param("preview", "false")
                                .session(empSession.httpSession()))
                                .andExpect(status().isForbidden());

                // Revocar permiso
                mockMvc.perform(delete("/api/documentos/{id}/permisos/{permisoId}", docId, permisoId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isNoContent());

                mockMvc.perform(get("/api/documentos/{id}", docId).session(empSession.httpSession()))
                                .andExpect(status().isForbidden());
        }

        @Test
        void permisosInicialesEnRegistroYEdicionInPlaceDePermiso_funcionanConValidaciones() throws Exception {
                AuthSession respSession = login(respCont.getUsername());
                AuthSession empSession = login(empVen.getUsername());

                // Endpoint de destinatarios para /documentos/nuevo
                mockMvc.perform(get("/api/documentos/permisos/destinatarios-usuarios")
                                .session(empSession.httpSession()))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/api/documentos/permisos/destinatarios-usuarios")
                                .session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(greaterThanOrEqualTo(2)))
                                .andExpect(jsonPath("$[*].id", not(hasItem(respCont.getId().intValue()))));

                // Empleado con subida no puede asignar permisos iniciales
                String empWithPermsMeta = """
                                {
                                  "nombre": "No Permitido %s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "DEPARTAMENTAL",
                                  "permisosIniciales": [
                                    {
                                      "usuarioId": %d,
                                      "puedeVer": true,
                                      "puedeDescargar": true,
                                      "puedeEditar": false
                                    }
                                  ]
                                }
                                """.formatted(suffix, catFact.getId(), deptoVen.getId(), respCont.getId());
                mockMvc.perform(multipart("/api/documentos")
                                .file(new MockMultipartFile("metadata", "metadata.json",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                empWithPermsMeta.getBytes(StandardCharsets.UTF_8)))
                                .file(new MockMultipartFile("archivo", "noperm.pdf", MediaType.APPLICATION_PDF_VALUE,
                                                crearPdfMinimo("Sin permiso " + suffix)))
                                .session(empSession.httpSession())
                                .cookie(empSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", empSession.xsrfHeader()))
                                .andExpect(status().isForbidden());

                // Registro con permisos iniciales para documento CONFIDENCIAL
                String createWithPermsMeta = """
                                {
                                  "nombre": "Confidencial Con Permisos %s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "CONFIDENCIAL",
                                  "permisosIniciales": [
                                    {
                                      "usuarioId": %d,
                                      "puedeVer": true,
                                      "puedeDescargar": false,
                                      "puedeEditar": false,
                                      "motivo": "Lectura inicial"
                                    }
                                  ]
                                }
                                """.formatted(suffix, catFact.getId(), deptoCont.getId(), empVen.getId());

                MvcResult created = mockMvc.perform(multipart("/api/documentos")
                                .file(new MockMultipartFile("metadata", "metadata.json",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                createWithPermsMeta.getBytes(StandardCharsets.UTF_8)))
                                .file(new MockMultipartFile("archivo", "conf_init.pdf", MediaType.APPLICATION_PDF_VALUE,
                                                crearPdfMinimo("Confidencial Inicial " + suffix)))
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andReturn();
                Long docId = objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
                createdDocIds.add(docId);

                // empVen tiene lectura desde el alta, pero no descarga
                mockMvc.perform(get("/api/documentos/{id}", docId).session(empSession.httpSession()))
                                .andExpect(status().isOk());
                mockMvc.perform(get("/api/documentos/{id}/archivo", docId)
                                .param("preview", "false")
                                .session(empSession.httpSession()))
                                .andExpect(status().isForbidden());

                MvcResult listRes = mockMvc.perform(get("/api/documentos/{id}/permisos", docId)
                                .session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(1))
                                .andReturn();
                Long permisoId = objectMapper.readTree(listRes.getResponse().getContentAsString()).get(0).path("id")
                                .asLong();

                // Edición in-place sobre el mismo usuario habilitando descarga y edición
                String updateSameRecipient = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": true,
                                  "puedeEditar": true,
                                  "motivo": "Edición directa",
                                  "expiraEn": "2027-12-31T23:59:00"
                                }
                                """.formatted(empVen.getId());
                mockMvc.perform(put("/api/documentos/{id}/permisos/{permisoId}", docId, permisoId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(updateSameRecipient))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.usuarioId").value(empVen.getId()))
                                .andExpect(jsonPath("$.puedeDescargar").value(true))
                                .andExpect(jsonPath("$.puedeEditar").value(true))
                                .andExpect(jsonPath("$.motivo").value("Edición directa"));

                mockMvc.perform(get("/api/documentos/{id}/archivo", docId)
                                .param("preview", "false")
                                .session(empSession.httpSession()))
                                .andExpect(status().isOk());

                // Edición cambiando destinatario de usuario a departamento (deptoVen)
                String updateSwitchToDept = """
                                {
                                  "departamentoId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": false,
                                  "puedeEditar": false,
                                  "motivo": "Reasignado a área"
                                }
                                """.formatted(deptoVen.getId());
                mockMvc.perform(put("/api/documentos/{id}/permisos/{permisoId}", docId, permisoId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(updateSwitchToDept))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.departamentoId").value(deptoVen.getId()))
                                .andExpect(jsonPath("$.usuarioId").doesNotExist())
                                .andExpect(jsonPath("$.motivo").value("Reasignado a área"));

                // Si existe otro permiso activo para empVen, PUT cambiando el de deptoVen hacia
                // empVen falla con 400
                String grantUserBody = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": false,
                                  "puedeEditar": false
                                }
                                """.formatted(empVen.getId());
                mockMvc.perform(post("/api/documentos/{id}/permisos", docId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(grantUserBody))
                                .andExpect(status().isCreated());

                String duplicateRecipientUpdate = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": true,
                                  "puedeEditar": false
                                }
                                """.formatted(empVen.getId());
                mockMvc.perform(put("/api/documentos/{id}/permisos/{permisoId}", docId, permisoId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(duplicateRecipientUpdate))
                                .andExpect(status().isBadRequest());
        }

        @Test
        void autoPermisoYPermisoDelCreador_estanProtegidosYDepartamentoEsAditivo() throws Exception {
                AuthSession adminSession = login(adminTi.getUsername());
                AuthSession respSession = login(respCont.getUsername());

                // 1. No puede auto-asignarse permisos iniciales en el registro
                // (/documentos/nuevo)
                String selfInitMeta = """
                                {
                                  "nombre": "Auto Permiso Registro %s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "DEPARTAMENTAL",
                                  "permisosIniciales": [
                                    {
                                      "usuarioId": %d,
                                      "puedeVer": true,
                                      "puedeDescargar": false,
                                      "puedeEditar": false
                                    }
                                  ]
                                }
                                """.formatted(suffix, catFact.getId(), deptoCont.getId(), respCont.getId());
                mockMvc.perform(multipart("/api/documentos")
                                .file(new MockMultipartFile("metadata", "metadata.json",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                selfInitMeta.getBytes(StandardCharsets.UTF_8)))
                                .file(new MockMultipartFile("archivo", "self_init.pdf", MediaType.APPLICATION_PDF_VALUE,
                                                crearPdfMinimo("Auto Permiso " + suffix)))
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isBadRequest());

                // 2. Documento RESTRINGIDO creado por adminTi en deptoCont genera permiso
                // automático para el creador
                String restrMeta = """
                                {
                                  "nombre": "Restringido Protegido %s",
                                  "categoriaId": %d,
                                  "departamentoId": %d,
                                  "fechaDocumento": "2026-11-26",
                                  "nivelConfidencialidad": "RESTRINGIDO"
                                }
                                """.formatted(suffix, catFact.getId(), deptoCont.getId());
                MvcResult created = mockMvc.perform(multipart("/api/documentos")
                                .file(new MockMultipartFile("metadata", "metadata.json",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                restrMeta.getBytes(StandardCharsets.UTF_8)))
                                .file(new MockMultipartFile("archivo", "restr_prot.pdf",
                                                MediaType.APPLICATION_PDF_VALUE,
                                                crearPdfMinimo("Restringido Protegido " + suffix)))
                                .session(adminSession.httpSession())
                                .cookie(adminSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", adminSession.xsrfHeader()))
                                .andExpect(status().isCreated())
                                .andReturn();
                Long docId = objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
                createdDocIds.add(docId);

                mockMvc.perform(get("/api/documentos/{id}/permisos/destinatarios-usuarios", docId)
                                .session(adminSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$[*].id", not(hasItem(adminTi.getId().intValue()))));

                MvcResult listCreator = mockMvc.perform(get("/api/documentos/{id}/permisos", docId)
                                .session(adminSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(1))
                                .andReturn();
                Long creatorPermId = objectMapper.readTree(listCreator.getResponse().getContentAsString()).get(0)
                                .path("id").asLong();

                // Bloquea POST, PUT y DELETE sobre el propio usuario creador
                String selfGrant = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": false,
                                  "puedeEditar": false
                                }
                                """.formatted(adminTi.getId());
                mockMvc.perform(post("/api/documentos/{id}/permisos", docId)
                                .session(adminSession.httpSession())
                                .cookie(adminSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(selfGrant))
                                .andExpect(status().isBadRequest());

                mockMvc.perform(put("/api/documentos/{id}/permisos/{permisoId}", docId, creatorPermId)
                                .session(adminSession.httpSession())
                                .cookie(adminSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(selfGrant))
                                .andExpect(status().isBadRequest());

                mockMvc.perform(delete("/api/documentos/{id}/permisos/{permisoId}", docId, creatorPermId)
                                .session(adminSession.httpSession())
                                .cookie(adminSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", adminSession.xsrfHeader()))
                                .andExpect(status().isBadRequest());

                // 3. Un segundo gestor (respCont con edición) tampoco puede editar ni revocar
                // al creador
                String grantRespEdit = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": true,
                                  "puedeEditar": true
                                }
                                """.formatted(respCont.getId());
                mockMvc.perform(post("/api/documentos/{id}/permisos", docId)
                                .session(adminSession.httpSession())
                                .cookie(adminSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(grantRespEdit))
                                .andExpect(status().isCreated());

                mockMvc.perform(get("/api/documentos/{id}/permisos/destinatarios-usuarios", docId)
                                .session(respSession.httpSession()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$[*].id", not(hasItem(respCont.getId().intValue()))))
                                .andExpect(jsonPath("$[*].id", not(hasItem(adminTi.getId().intValue()))));

                String tamperCreator = """
                                {
                                  "usuarioId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": false,
                                  "puedeEditar": false
                                }
                                """.formatted(adminTi.getId());
                mockMvc.perform(put("/api/documentos/{id}/permisos/{permisoId}", docId, creatorPermId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(tamperCreator))
                                .andExpect(status().isBadRequest());

                mockMvc.perform(delete("/api/documentos/{id}/permisos/{permisoId}", docId, creatorPermId)
                                .session(respSession.httpSession())
                                .cookie(respSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", respSession.xsrfHeader()))
                                .andExpect(status().isBadRequest());

                // 4. Permiso restrictivo al departamento propio es aditivo y no degrada al
                // creador
                String deptReadOnly = """
                                {
                                  "departamentoId": %d,
                                  "puedeVer": true,
                                  "puedeDescargar": false,
                                  "puedeEditar": false,
                                  "motivo": "Lectura general del área"
                                }
                                """.formatted(deptoSis.getId());
                mockMvc.perform(post("/api/documentos/{id}/permisos", docId)
                                .session(adminSession.httpSession())
                                .cookie(adminSession.xsrfCookie())
                                .header("X-XSRF-TOKEN", adminSession.xsrfHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(deptReadOnly))
                                .andExpect(status().isCreated());

                mockMvc.perform(get("/api/documentos/{id}/archivo", docId)
                                .param("preview", "false")
                                .session(adminSession.httpSession()))
                                .andExpect(status().isOk());
                mockMvc.perform(get("/api/documentos/{id}/permisos", docId)
                                .session(adminSession.httpSession()))
                                .andExpect(status().isOk());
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

                MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
                Cookie cookieAfter = loginResult.getResponse().getCookie("XSRF-TOKEN");
                Cookie activeCookie = cookieAfter != null ? cookieAfter : xsrfCookie;
                return new AuthSession(session, activeCookie, activeCookie.getValue());
        }

        private Usuario crearUsuario(String username, Departamento depto, Rol rol) {
                Usuario u = usuarioRepository.save(Usuario.builder()
                                .username(username)
                                .email(username + "@tecnofilm.local")
                                .passwordHash(passwordEncoder.encode(TEST_PWD))
                                .nombres("Usuario")
                                .apellidos("Detalle76")
                                .departamento(depto)
                                .roles(Set.of(rol))
                                .puedeSubirDocumentos(true)
                                .activo(true)
                                .requiereCambioPassword(false)
                                .build());
                createdUserIds.add(u.getId());
                return u;
        }

        private record AuthSession(MockHttpSession httpSession, Cookie xsrfCookie, String xsrfHeader) {
        }
}
