package com.tecnofilm.gestiondocumental.dto.usuario;

import java.time.LocalDateTime;
import java.util.Set;

public record UsuarioResponse(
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
        Boolean activo,
        Boolean requiereCambioPassword,
        LocalDateTime ultimoAcceso,
        LocalDateTime creadoEn,
        LocalDateTime actualizadoEn
) {
}
