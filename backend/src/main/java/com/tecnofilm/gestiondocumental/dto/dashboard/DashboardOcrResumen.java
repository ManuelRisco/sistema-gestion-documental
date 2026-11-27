package com.tecnofilm.gestiondocumental.dto.dashboard;

public record DashboardOcrResumen(
        long pendientes,
        long procesando,
        long completados,
        long errores
) {
}
