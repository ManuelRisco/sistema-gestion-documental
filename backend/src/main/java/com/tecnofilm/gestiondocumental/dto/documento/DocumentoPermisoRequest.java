package com.tecnofilm.gestiondocumental.dto.documento;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record DocumentoPermisoRequest(
        Long usuarioId,
        Long departamentoId,
        Boolean puedeVer,
        Boolean puedeDescargar,
        Boolean puedeEditar,
        @Size(max = 255, message = "El motivo no debe exceder 255 caracteres")
        String motivo,
        LocalDateTime expiraEn
) {
    @AssertTrue(message = "Debe especificar exclusivamente usuarioId o departamentoId, nunca ambos")
    public boolean isDestinatarioValido() {
        return (usuarioId != null && departamentoId == null)
                || (usuarioId == null && departamentoId != null);
    }
}
