package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;

import java.math.BigDecimal;

public record OcrExtractionResult(
        String textoExtraido,
        MetodoExtraccionOcr metodoExtraccion,
        int paginasProcesadas,
        BigDecimal confianzaPromedio
) {
}
