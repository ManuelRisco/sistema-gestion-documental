package com.tecnofilm.gestiondocumental.dto.documento;

import java.time.LocalDateTime;

public record DocumentoPermisoResponse(
        Long id,
        Long documentoId,
        Long usuarioId,
        String username,
        Long departamentoId,
        String departamentoNombre,
        Boolean puedeVer,
        Boolean puedeDescargar,
        Boolean puedeEditar,
        String motivo,
        String otorgadoPorUsername,
        LocalDateTime expiraEn,
        Boolean activo,
        LocalDateTime creadoEn
) {
}
