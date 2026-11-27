package com.tecnofilm.gestiondocumental.dto.documento;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;

import java.time.LocalDateTime;

/**
 * Metadatos seguros de versión documental (nunca expone rutas físicas ni nombres internos).
 */
public record DocumentoVersionResponse(
        Long id,
        Integer numeroVersion,
        String nombreOriginal,
        String tipoMime,
        String extension,
        Long tamanoBytes,
        String sha256,
        String comentarioVersion,
        Boolean esActual,
        EstadoAntivirus estadoAntivirus,
        String subidoPorUsername,
        LocalDateTime creadoEn
) {
}
