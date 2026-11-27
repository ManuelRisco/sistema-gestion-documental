package com.tecnofilm.gestiondocumental.dto.auditoria;

import java.time.LocalDateTime;

public record AuditoriaResponse(
        Long id,
        Long usuarioId,
        String username,
        String usernameIntento,
        Long documentoId,
        String documentoCodigo,
        String accion,
        String entidadAfectada,
        Long entidadId,
        String ipOrigen,
        String userAgent,
        String detalles,
        LocalDateTime fechaEvento
) {
}
