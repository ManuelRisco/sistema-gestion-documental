package com.tecnofilm.gestiondocumental.storage;

public record ValidatedFileInfo(
        String nombreOriginalSanitizado,
        String extension,
        String tipoMimeReal,
        long tamanoBytes
) {
}
