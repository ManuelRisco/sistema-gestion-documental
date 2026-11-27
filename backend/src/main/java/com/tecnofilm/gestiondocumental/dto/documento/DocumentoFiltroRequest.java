package com.tecnofilm.gestiondocumental.dto.documento;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;

import java.time.LocalDate;

public record DocumentoFiltroRequest(
        String nombre,
        String codigo,
        Long departamentoId,
        Long categoriaId,
        LocalDate fechaDesde,
        LocalDate fechaHasta,
        String numeroDocumento,
        String rucEmisor,
        String proveedor,
        Long registradoPorId,
        EstadoDocumento estado,
        NivelConfidencialidad nivelConfidencialidad
) {
}
