package com.tecnofilm.gestiondocumental.dto.auth;

import java.time.LocalDateTime;
import java.util.Set;

public record AuthUserResponse(
        Long id,
        String username,
        String email,
        String nombres,
        String apellidos,
        Long departamentoId,
        String departamentoCodigo,
        String departamentoNombre,
        Set<String> roles,
        Boolean puedeSubirDocumentos,
        Boolean requiereCambioPassword,
        LocalDateTime ultimoAcceso
) {
}
