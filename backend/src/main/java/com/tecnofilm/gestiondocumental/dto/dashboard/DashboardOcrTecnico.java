package com.tecnofilm.gestiondocumental.dto.dashboard;

import java.util.List;

public record DashboardOcrTecnico(
        boolean enabled,
        boolean tesseractDisponible,
        boolean idiomaDisponible,
        String idiomaConfigurado,
        List<String> erroresConfiguracion
) {
}
