package com.tecnofilm.gestiondocumental.storage;

import com.tecnofilm.gestiondocumental.exception.StorageException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Calcula hashes SHA-256 en streaming sin cargar archivos completos en memoria.
 */
@Service
public class Sha256Service {

    private static final int BUFFER_SIZE = 8192;

    public String calculate(MultipartFile file) {
        try (InputStream is = file.getInputStream()) {
            return calculate(is);
        } catch (IOException ex) {
            throw new StorageException("No se pudo leer el archivo para calcular su firma SHA-256", ex);
        }
    }

    public String calculate(Path path) {
        try (InputStream is = Files.newInputStream(path)) {
            return calculate(is);
        } catch (IOException ex) {
            throw new StorageException("No se pudo leer el archivo almacenado para calcular SHA-256", ex);
        }
    }

    public String calculate(InputStream inputStream) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[BUFFER_SIZE];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new StorageException("Algoritmo SHA-256 no disponible en la JVM", ex);
        }
    }
}
