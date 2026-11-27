package com.tecnofilm.gestiondocumental.dto.dashboard;

public record DashboardAgrupacionItem(
        Long id,
        String codigo,
        String nombre,
        long total
) {
}
