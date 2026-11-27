package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.usuario.CambiarPasswordRequest;
import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioCreateRequest;
import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioResponse;
import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioUpdateRequest;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class UsuarioServiceIntegrationTest {

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
    void deberiaCrearActualizarYCambiarPasswordConBcrypt() {
        Departamento deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc()
                .stream()
                .filter(d -> "CONT".equals(d.getCodigo()))
                .findFirst()
                .orElseThrow();

        UsuarioResponse creado = usuarioService.crear(new UsuarioCreateRequest(
                "nuevo.contador",
                "nuevo.contador@tecnofilm.local",
                "ClaveInicial#2026",
                "Ana Lucía",
                "Vega Quispe",
                deptoCont.getId(),
                Set.of("EMPLEADO"),
                true
        ));

        assertThat(creado.username()).isEqualTo("nuevo.contador");
        assertThat(creado.roles()).containsExactly("EMPLEADO");
        assertThat(creado.departamentoCodigo()).isEqualTo("CONT");

        Usuario entidad = usuarioRepository.findByIdAndEliminadoEnIsNull(creado.id()).orElseThrow();
        assertThat(passwordEncoder.matches("ClaveInicial#2026", entidad.getPasswordHash())).isTrue();

        UsuarioResponse actualizado = usuarioService.actualizar(creado.id(), new UsuarioUpdateRequest(
                "ana.vega@tecnofilm.local",
                "Ana Lucía",
                "Vega Ramos",
                deptoCont.getId(),
                Set.of("RESPONSABLE_AREA"),
                true
        ));
        assertThat(actualizado.roles()).containsExactly("RESPONSABLE_AREA");

        assertThatThrownBy(() -> usuarioService.cambiarPassword(
                creado.id(), new CambiarPasswordRequest("Incorrecta#1", "NuevaClave#2026")
        )).isInstanceOf(BusinessRuleException.class);

        usuarioService.cambiarPassword(
                creado.id(), new CambiarPasswordRequest("ClaveInicial#2026", "NuevaClave#2026")
        );
        Usuario actualizadoPwd = usuarioRepository.findByIdAndEliminadoEnIsNull(creado.id()).orElseThrow();
        assertThat(passwordEncoder.matches("NuevaClave#2026", actualizadoPwd.getPasswordHash())).isTrue();
        assertThat(actualizadoPwd.getRequiereCambioPassword()).isFalse();
    }

    @Test
    void deberiaImpedirModificarPropiosRolesYDesactivarCuentaPropiaYPermitirEstadoOtros() {
        Usuario admin = usuarioRepository.findByUsernameAndEliminadoEnIsNull("admin.ti").orElseThrow();
        Usuario otro = usuarioRepository.findByUsernameAndEliminadoEnIsNull("emp.ventas").orElseThrow();

        assertThatThrownBy(() -> usuarioService.actualizar(admin.getId(), new UsuarioUpdateRequest(
                admin.getEmail(),
                admin.getNombres(),
                admin.getApellidos(),
                admin.getDepartamento().getId(),
                Set.of("EMPLEADO"),
                true
        ))).isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> usuarioService.cambiarEstado(admin.getId(), false))
                .isInstanceOf(BusinessRuleException.class);

        UsuarioResponse desactivado = usuarioService.cambiarEstado(otro.getId(), false);
        assertThat(desactivado.activo()).isFalse();

        UsuarioResponse reactivado = usuarioService.cambiarEstado(otro.getId(), true);
        assertThat(reactivado.activo()).isTrue();
    }
}
