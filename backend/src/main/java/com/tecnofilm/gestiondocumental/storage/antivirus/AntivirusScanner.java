package com.tecnofilm.gestiondocumental.storage.antivirus;

import java.nio.file.Path;

/**
 * Contrato para integración de motores antivirus (p.ej. ClamAV) previo a producción.
 */
public interface AntivirusScanner {

    AntivirusScanResult scan(Path filePath, String originalFilename);

    boolean isOperational();
}
