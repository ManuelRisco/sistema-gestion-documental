package com.tecnofilm.gestiondocumental.storage.antivirus;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;

public record AntivirusScanResult(
        EstadoAntivirus estado,
        String detalle
) {
}
