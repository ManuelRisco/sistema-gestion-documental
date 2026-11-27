package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaRequest;
import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaResponse;
import com.tecnofilm.gestiondocumental.exception.DuplicateResourceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class CategoriaDocumentoServiceIntegrationTest {

    @Autowired
    private CategoriaDocumentoService categoriaService;

    @Test
    void deberiaListarYCrearCategoriaSinDuplicados() {
        List<CategoriaResponse> iniciales = categoriaService.listar(true);
        assertThat(iniciales).hasSizeGreaterThanOrEqualTo(9);

        CategoriaResponse creada = categoriaService.crear(
                new CategoriaRequest("guia", "Guías de Remisión", "Documentos de despacho", true)
        );
        assertThat(creada.codigo()).isEqualTo("GUIA");
        assertThat(creada.activo()).isTrue();

        assertThatThrownBy(() -> categoriaService.crear(
                new CategoriaRequest("GUIA", "Otro Nombre", null, true)
        )).isInstanceOf(DuplicateResourceException.class);
    }
}
