package com.tecnofilm.gestiondocumental.dto.documento;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Respuesta estructurada HTTP 409 cuando se detecta un archivo con SHA-256 ya registrado,
 * permitiendo al usuario cancelar o confirmar explícitamente el registro independiente.
 */
public record DuplicateFileWarningResponse(
        LocalDateTime timestamp,
        int status,
        String error,
        String message,
        String path,
        boolean duplicadoDetectado,
        String sha256,
        int cantidadCoincidencias,
        List<String> documentosCoincidentesVisibles
) {
}
