package com.tecnofilm.gestiondocumental.dto.departamento;

import java.time.LocalDateTime;

public record DepartamentoResponse(
        Long id,
        String codigo,
        String nombre,
        String descripcion,
        Boolean activo,
        LocalDateTime creadoEn,
        LocalDateTime actualizadoEn
) {
}
