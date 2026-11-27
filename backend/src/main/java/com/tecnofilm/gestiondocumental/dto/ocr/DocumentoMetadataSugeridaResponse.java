package com.tecnofilm.gestiondocumental.dto.ocr;

import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record DocumentoMetadataSugeridaResponse(
        String analysisId,
        String sha256,
        MetodoExtraccionOcr metodoExtraccion,
        BigDecimal confianzaOcrPromedio,
        String tipoDocumentoDetectado,
        String categoriaSugeridaCodigo,
        String rucEmisor,
        Boolean rucEmisorValido,
        String razonSocialEmisor,
        String serie,
        String correlativo,
        String numeroDocumento,
        LocalDate fechaEmision,
        String moneda,
        BigDecimal baseImponible,
        BigDecimal igv,
        BigDecimal importeTotal,
        String clienteTipoDocumento,
        String clienteNumeroDocumento,
        String clienteNombre,
        List<String> camposReconocidos,
        List<String> camposNoReconocidos,
        Map<String, Double> confianzaPorCampo,
        List<String> advertencias
) {
}
