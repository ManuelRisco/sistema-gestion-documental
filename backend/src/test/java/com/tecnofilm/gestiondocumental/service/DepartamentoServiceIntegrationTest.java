package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoRequest;
import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoResponse;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.exception.DuplicateResourceException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class DepartamentoServiceIntegrationTest {

    @Autowired
    private DepartamentoService departamentoService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @BeforeEach
    void autenticarAdmin() {
        Usuario admin = usuarioRepository.findByUsernameAndEliminadoEnIsNull("admin.ti").orElseThrow();
        CustomUserDetails details = new CustomUserDetails(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void deberiaListarDepartamentosSembrados() {
        List<DepartamentoResponse> lista = departamentoService.listar(true);
        assertThat(lista).hasSizeGreaterThanOrEqualTo(7);
        assertThat(lista).extracting(DepartamentoResponse::codigo).contains("SIS", "CONT", "VEN");
    }

    @Test
    void deberiaCrearActualizarDesactivarYEliminarDepartamento() {
        DepartamentoResponse creado = departamentoService.crear(
                new DepartamentoRequest("calidad", "Gestión de Calidad", "Control ISO y auditorías de planta")
        );

        assertThat(creado.id()).isNotNull();
        assertThat(creado.codigo()).isEqualTo("CALIDAD");
        assertThat(creado.activo()).isTrue();

        assertThatThrownBy(() -> departamentoService.crear(
                new DepartamentoRequest("CALIDAD", "Otro Nombre", null)
        )).isInstanceOf(DuplicateResourceException.class);

        DepartamentoResponse actualizado = departamentoService.actualizar(
                creado.id(),
                new DepartamentoRequest("CAL", "Calidad y Normas", "Actualizado")
        );
        assertThat(actualizado.codigo()).isEqualTo("CAL");
        assertThat(actualizado.nombre()).isEqualTo("Calidad y Normas");

        DepartamentoResponse inactivo = departamentoService.cambiarEstado(creado.id(), false);
        assertThat(inactivo.activo()).isFalse();

        departamentoService.eliminarLogico(creado.id());
        assertThatThrownBy(() -> departamentoService.obtenerPorId(creado.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
