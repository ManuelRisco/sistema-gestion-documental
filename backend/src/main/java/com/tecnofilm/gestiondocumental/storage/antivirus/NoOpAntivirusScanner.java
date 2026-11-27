package com.tecnofilm.gestiondocumental.storage.antivirus;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Implementación explícita para entornos de desarrollo local sin demonio antivirus activo.
 * Nunca simula un resultado LIMPIO: registra el estado real NO_ESCANEADO.
 */
@Component
@ConditionalOnProperty(name = "app.antivirus.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpAntivirusScanner implements AntivirusScanner {

    @Override
    public AntivirusScanResult scan(Path filePath, String originalFilename) {
        return new AntivirusScanResult(
                EstadoAntivirus.NO_ESCANEADO,
                "Análisis antivirus deshabilitado en este entorno (app.antivirus.enabled=false)"
        );
    }

    @Override
    public boolean isOperational() {
        return false;
    }
}
