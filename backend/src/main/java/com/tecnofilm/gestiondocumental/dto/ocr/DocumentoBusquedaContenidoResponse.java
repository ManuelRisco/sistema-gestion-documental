package com.tecnofilm.gestiondocumental.dto.ocr;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;

import java.time.LocalDate;

public record DocumentoBusquedaContenidoResponse(
        Long documentoId,
        String codigo,
        String nombre,
        Long departamentoId,
        String departamentoNombre,
        Long categoriaId,
        String categoriaNombre,
        LocalDate fechaDocumento,
        String numeroDocumento,
        String rucEmisor,
        String proveedor,
        NivelConfidencialidad nivelConfidencialidad,
        EstadoDocumento estado,
        Long versionId,
        Integer numeroVersion,
        EstadoOcr estadoOcr,
        Double relevancia,
        String origenCoincidencia,
        String fragmento
) {
}
