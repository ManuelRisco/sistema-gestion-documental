package com.tecnofilm.gestiondocumental.storage;

public record StoredFileInfo(
        String nombreOriginalSanitizado,
        String nombreInterno,
        String rutaRelativa,
        String extension,
        String tipoMimeReal,
        long tamanoBytes,
        String sha256
) {
}
