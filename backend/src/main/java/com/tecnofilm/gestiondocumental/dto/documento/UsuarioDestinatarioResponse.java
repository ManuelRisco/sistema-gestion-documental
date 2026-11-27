package com.tecnofilm.gestiondocumental.dto.documento;

public record UsuarioDestinatarioResponse(
        Long id,
        String username,
        String nombreCompleto,
        String departamentoNombre
) {
}
