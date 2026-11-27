package com.tecnofilm.gestiondocumental.dto.dashboard;

import java.util.List;

public record DashboardResumenResponse(
        long totalDocumentos,
        long almacenamientoBytes,
        List<DashboardAgrupacionItem> porDepartamento,
        List<DashboardAgrupacionItem> porCategoria,
        DashboardOcrResumen ocr,
        DashboardOcrTecnico ocrTecnico,
        List<DashboardDocumentoReciente> documentosRecientes
) {
}
