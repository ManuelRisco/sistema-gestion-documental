package com.tecnofilm.gestiondocumental.dto.documento;

import org.springframework.core.io.Resource;

public record ArchivoDescargaPayload(
        Resource resource,
        String nombreOriginal,
        String tipoMime,
        long tamanoBytes,
        boolean inline
) {
}
