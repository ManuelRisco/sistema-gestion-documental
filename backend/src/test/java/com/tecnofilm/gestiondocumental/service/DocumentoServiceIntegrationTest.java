package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoCreateRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoFiltroRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoUpdateRequest;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.entity.enums.OrigenRegistro;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class DocumentoServiceIntegrationTest {

    @Autowired
    private DocumentoService documentoService;

    @Autowired
    private DepartamentoRepository departamentoRepository;

    @Autowired
    private CategoriaDocumentoRepository categoriaRepository;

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
    void deberiaRegistrarBuscarArchivarYEliminarDocumento() {
        Departamento deptoCont = departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc()
                .stream()
                .filter(d -> "CONT".equals(d.getCodigo()))
                .findFirst()
                .orElseThrow();
        CategoriaDocumento catFact = categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc()
                .stream()
                .filter(c -> "FACT".equals(c.getCodigo()))
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> documentoService.crear(new DocumentoCreateRequest(
                "Factura inválida",
                null,
                catFact.getId(),
                deptoCont.getId(),
                LocalDate.of(2026, 11, 20),
                "F001-000123",
                "Proveedor SAC",
                "20123456789",
                NivelConfidencialidad.DEPARTAMENTAL,
                OrigenRegistro.NUEVO_DOCUMENTO,
                true,
                "Archivador A-1",
                "{json-invalido",
                Set.of()
        ))).isInstanceOf(BusinessRuleException.class);

        DocumentoResponse doc1 = documentoService.crear(new DocumentoCreateRequest(
                "Factura de suministro eléctrico",
                "Recibo mensual de planta",
                catFact.getId(),
                deptoCont.getId(),
                LocalDate.of(2026, 11, 20),
                "F001-000999",
                "Luz del Sur S.A.A.",
                "20331898008",
                NivelConfidencialidad.DEPARTAMENTAL,
                OrigenRegistro.NUEVO_DOCUMENTO,
                true,
                "Archivador CONT-2026-01",
                "{\"centroCosto\":\"PLANTA-01\",\"moneda\":\"PEN\"}",
                Set.of()
        ));

        DocumentoResponse doc2 = documentoService.crear(new DocumentoCreateRequest(
                "Factura de insumos plásticos",
                null,
                catFact.getId(),
                deptoCont.getId(),
                LocalDate.of(2026, 11, 21),
                "F002-000555",
                "Polímeros Perú S.A.C.",
                "20555555551",
                NivelConfidencialidad.DEPARTAMENTAL,
                OrigenRegistro.DIGITALIZACION_HISTORICA,
                false,
                null,
                null,
                Set.of()
        ));

        assertThat(doc1.codigo()).startsWith("DOC-CONT-2026-");
        assertThat(doc2.codigo()).startsWith("DOC-CONT-2026-");
        assertThat(doc2.codigo()).isNotEqualTo(doc1.codigo());
        assertThat(doc1.registradoPorUsername()).isEqualTo("admin.ti");

        PageResponse<DocumentoResponse> resultadoBusqueda = documentoService.buscar(
                new DocumentoFiltroRequest(
                        "eléctrico",
                        null,
                        deptoCont.getId(),
                        catFact.getId(),
                        LocalDate.of(2026, 11, 1),
                        LocalDate.of(2026, 11, 30),
                        null,
                        "20331898008",
                        null,
                        null,
                        EstadoDocumento.ACTIVO,
                        null
                ),
                PageRequest.of(0, 10)
        );
        assertThat(resultadoBusqueda.content()).hasSize(1);
        assertThat(resultadoBusqueda.content().getFirst().id()).isEqualTo(doc1.id());

        DocumentoResponse archivado = documentoService.archivar(doc1.id());
        assertThat(archivado.estado()).isEqualTo(EstadoDocumento.ARCHIVADO);

        assertThatThrownBy(() -> documentoService.actualizar(doc1.id(), new DocumentoUpdateRequest(
                "Intento editar archivado",
                null,
                catFact.getId(),
                LocalDate.of(2026, 11, 20),
                null,
                null,
                null,
                NivelConfidencialidad.DEPARTAMENTAL,
                true,
                null,
                null,
                Set.of()
        ))).isInstanceOf(BusinessRuleException.class);

        documentoService.desarchivar(doc1.id());
        documentoService.eliminarLogico(doc1.id());
        assertThatThrownBy(() -> documentoService.obtenerPorId(doc1.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
