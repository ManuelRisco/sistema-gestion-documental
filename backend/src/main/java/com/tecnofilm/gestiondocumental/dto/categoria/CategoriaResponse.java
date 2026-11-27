package com.tecnofilm.gestiondocumental.dto.categoria;

import java.time.LocalDateTime;

public record CategoriaResponse(
        Long id,
        String codigo,
        String nombre,
        String descripcion,
        Boolean requiereOcrPorDefecto,
        Boolean activo,
        LocalDateTime creadoEn,
        LocalDateTime actualizadoEn
) {
}
