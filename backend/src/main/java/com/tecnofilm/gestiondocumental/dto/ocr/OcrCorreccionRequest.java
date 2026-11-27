package com.tecnofilm.gestiondocumental.dto.ocr;

import jakarta.validation.constraints.NotBlank;

public record OcrCorreccionRequest(
        @NotBlank(message = "El texto corregido es obligatorio")
        String textoCorregido
) {
}
