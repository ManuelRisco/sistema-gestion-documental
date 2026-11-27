package com.tecnofilm.gestiondocumental.dto.categoria;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CategoriaRequest(
        @NotBlank(message = "El código de categoría es obligatorio")
        @Size(min = 2, max = 20, message = "El código debe tener entre 2 y 20 caracteres")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "El código solo puede contener letras, números, guion o guion bajo")
        String codigo,

        @NotBlank(message = "El nombre de la categoría es obligatorio")
        @Size(max = 100, message = "El nombre no debe exceder 100 caracteres")
        String nombre,

        @Size(max = 255, message = "La descripción no debe exceder 255 caracteres")
        String descripcion,

        Boolean requiereOcrPorDefecto
) {
}
