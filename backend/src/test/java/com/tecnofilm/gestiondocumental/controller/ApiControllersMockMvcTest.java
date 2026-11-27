package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApiControllersMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UsuarioRepository usuarioRepository;

    private CustomUserDetails adminUser;

    @BeforeEach
    void prepararUsuarioAutenticado() {
        Usuario admin = usuarioRepository.findByUsernameAndEliminadoEnIsNull("admin.ti").orElseThrow();
        admin.setRequiereCambioPassword(false);
        usuarioRepository.saveAndFlush(admin);
        adminUser = new CustomUserDetails(admin);
    }

    @Test
    void deberiaListarDepartamentosYCategorias() throws Exception {
        mockMvc.perform(get("/api/departamentos").param("soloActivos", "true").with(user(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codigo").exists());

        mockMvc.perform(get("/api/categorias").param("soloActivas", "true").with(user(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codigo").exists());
    }

    @Test
    void deberiaListarUsuariosYDocumentosPaginados() throws Exception {
        mockMvc.perform(get("/api/usuarios").with(user(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].password").doesNotExist())
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());

        mockMvc.perform(get("/api/documentos").with(user(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void deberiaRestringirAdministracionSoloAAdminTi() throws Exception {
        Usuario emp = usuarioRepository.findByUsernameAndEliminadoEnIsNull("emp.ventas").orElseThrow();
        emp.setRequiereCambioPassword(false);
        usuarioRepository.saveAndFlush(emp);
        CustomUserDetails empUser = new CustomUserDetails(emp);
        Cookie xsrfCookie = obtenerXsrfCookie();

        mockMvc.perform(get("/api/usuarios").with(user(empUser)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/departamentos")
                        .with(user(empUser))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"TEST\",\"nombre\":\"Test\",\"descripcion\":\"\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/categorias")
                        .with(user(empUser))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"TCAT\",\"nombre\":\"Test Cat\",\"descripcion\":\"\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void deberiaRetornar400ConErroresDeValidacionY404CuandoNoExiste() throws Exception {
        Cookie xsrfCookie = obtenerXsrfCookie();

        mockMvc.perform(post("/api/departamentos")
                        .with(user(adminUser))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"\",\"nombre\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.codigo").exists())
                .andExpect(jsonPath("$.fieldErrors.nombre").exists());

        mockMvc.perform(get("/api/documentos/999999").with(user(adminUser)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void deberiaCrearDepartamentoYDocumentoViaHttp() throws Exception {
        Cookie xsrfCookie = obtenerXsrfCookie();

        mockMvc.perform(post("/api/departamentos")
                        .with(user(adminUser))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"LEG\",\"nombre\":\"Legal y Cumplimiento\",\"descripcion\":\"Asesoría legal\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo").value("LEG"));

        mockMvc.perform(post("/api/documentos")
                        .with(user(adminUser))
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "nombre": "Contrato marco de servicios",
                                  "categoriaId": 2,
                                  "departamentoId": 1,
                                  "fechaDocumento": "2026-11-26",
                                  "numeroDocumento": "CTR-2026-01",
                                  "proveedor": "Servicios Generales S.A.C.",
                                  "rucEmisor": "20456789012",
                                  "nivelConfidencialidad": "DEPARTAMENTAL",
                                  "origenRegistro": "NUEVO_DOCUMENTO"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo").exists())
                .andExpect(jsonPath("$.registradoPorUsername").value("admin.ti"));
    }

    private Cookie obtenerXsrfCookie() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getCookie("XSRF-TOKEN");
    }
}
