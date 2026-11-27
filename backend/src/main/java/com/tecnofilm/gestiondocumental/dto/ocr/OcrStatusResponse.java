package com.tecnofilm.gestiondocumental.dto.ocr;

import java.util.List;

public record OcrStatusResponse(
        boolean enabled,
        boolean tesseractDisponible,
        boolean ejecutableCliDisponible,
        boolean tessdataDisponible,
        String idiomaConfigurado,
        boolean idiomaDisponible,
        List<String> erroresConfiguracion,
        long pendientes,
        long procesando,
        long completados,
        long errores
) {
}
