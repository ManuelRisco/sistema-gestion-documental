package com.tecnofilm.gestiondocumental.dto.dashboard;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;

import java.time.LocalDate;

public record DashboardDocumentoReciente(
        Long id,
        String codigo,
        String nombre,
        String departamentoNombre,
        LocalDate fechaDocumento,
        EstadoDocumento estado,
        NivelConfidencialidad nivelConfidencialidad
) {
}
