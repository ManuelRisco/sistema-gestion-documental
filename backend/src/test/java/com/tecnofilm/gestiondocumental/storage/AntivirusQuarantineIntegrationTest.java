package com.tecnofilm.gestiondocumental.storage;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoCreateRequest;
import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.entity.enums.OrigenRegistro;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import com.tecnofilm.gestiondocumental.service.DocumentoService;
import com.tecnofilm.gestiondocumental.storage.antivirus.AntivirusScanResult;
import com.tecnofilm.gestiondocumental.storage.antivirus.AntivirusScanner;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AntivirusQuarantineIntegrationTest {

    private static final Path TEMP_ROOT = crearDirTemporal();

    @DynamicPropertySource
    static void configureTempStorage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-path", () -> TEMP_ROOT.resolve("repo").toString());
        registry.add("app.storage.quarantine-path", () -> TEMP_ROOT.resolve("cuarentena").toString());
    }

    private static Path crearDirTemporal() {
        try {
            return Files.createTempDirectory("tecnofilm-av-test-");
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @MockitoBean
    private AntivirusScanner antivirusScanner;

    @Autowired
    private DocumentoService documentoService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private CategoriaDocumentoRepository categoriaRepository;

    @Autowired
    private AuditoriaRepository auditoriaRepository;

    @AfterAll
    void limpiarArchivos() {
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

    @Test
    void deberiaAislarArchivoInfectadoEnCuarentenaYRegistrarAuditoria() throws IOException {
        when(antivirusScanner.scan(any(), any()))
                .thenReturn(new AntivirusScanResult(EstadoAntivirus.INFECTADO, "Eicar-Test-Signature FOUND"));

        Usuario admin = usuarioRepository.findByUsernameAndEliminadoEnIsNull("admin.ti").orElseThrow();
        CustomUserDetails adminDetails = new CustomUserDetails(admin);
        Departamento sis = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc().stream()
                .filter(d -> "SIS".equals(d.getCodigo())).findFirst().orElseThrow();
        CategoriaDocumento cat = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc()
                .getFirst();

        byte[] pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%EICAR-TEST\ntrailer\n<<>>\n%%EOF\n"
                .getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("archivo", "infectado.pdf", "application/pdf", pdfBytes);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));
        try {
            assertThatThrownBy(() -> documentoService.crearConArchivo(
                    new DocumentoCreateRequest(
                            "Documento infectado",
                            null,
                            cat.getId(),
                            sis.getId(),
                            LocalDate.of(2026, 11, 26),
                            null,
                            null,
                            null,
                            NivelConfidencialidad.DEPARTAMENTAL,
                            OrigenRegistro.NUEVO_DOCUMENTO,
                            false,
                            null,
                            null,
                            Set.of()
                    ),
                    file,
                    null,
                    false
            )).isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cuarentena");
        } finally {
            SecurityContextHolder.clearContext();
        }

        try (var repoFiles = Files.walk(TEMP_ROOT.resolve("repo"))) {
            assertThat(repoFiles.filter(Files::isRegularFile).count()).isZero();
        }
        try (var qFiles = Files.walk(TEMP_ROOT.resolve("cuarentena"))) {
            assertThat(qFiles.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".quarantine")).count()).isEqualTo(1);
        }

        List<Auditoria> incidentes = auditoriaRepository.findTop20ByAccionOrderByFechaEventoDesc(
                AuditAction.ARCHIVO_INFECTADO_DETECTADO.name());
        assertThat(incidentes).isNotEmpty();
    }
}
