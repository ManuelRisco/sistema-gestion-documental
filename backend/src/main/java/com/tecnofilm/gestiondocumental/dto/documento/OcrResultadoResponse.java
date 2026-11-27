package com.tecnofilm.gestiondocumental.dto.documento;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OcrResultadoResponse(
        Long id,
        Long documentoId,
        Long versionId,
        EstadoOcr estado,
        MetodoExtraccionOcr metodoExtraccion,
        String textoExtraido,
        String textoCorregido,
        String textoEfectivo,
        String idioma,
        Integer paginasProcesadas,
        BigDecimal confianzaPromedio,
        String mensajeError,
        Integer intentos,
        Boolean revisadoManualmente,
        String revisadoPorUsername,
        LocalDateTime revisadoEn,
        LocalDateTime iniciadoEn,
        LocalDateTime completadoEn
) {
}
