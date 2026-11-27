package com.tecnofilm.gestiondocumental.exception;

import lombok.Getter;

import java.util.List;

@Getter
public class DuplicateFileContentException extends RuntimeException {

    private final String sha256;
    private final int cantidadCoincidencias;
    private final List<String> documentosCoincidentesVisibles;

    public DuplicateFileContentException(
            String message,
            String sha256,
            int cantidadCoincidencias,
            List<String> documentosCoincidentesVisibles
    ) {
        super(message);
        this.sha256 = sha256;
        this.cantidadCoincidencias = cantidadCoincidencias;
        this.documentosCoincidentesVisibles = documentosCoincidentesVisibles;
    }
}
