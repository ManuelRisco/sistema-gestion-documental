package com.tecnofilm.gestiondocumental.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "El nombre de usuario es obligatorio")
        @Size(max = 60, message = "El nombre de usuario no debe exceder 60 caracteres")
        String username,

        @NotBlank(message = "La contraseña es obligatoria")
        @Size(max = 72, message = "La contraseña excede la longitud máxima permitida")
        String password
) {
}
