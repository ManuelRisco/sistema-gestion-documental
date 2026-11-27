package com.tecnofilm.gestiondocumental.storage;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Servicio independiente de almacenamiento físico externo en sistema de archivos.
 * - Almacena fuera del proyecto y del frontend usando java.nio.file.
 * - Organiza por año/mes (YYYY/MM) con nombres internos UUID sin sobrescribir.
 * - Valida estrictamente contra path traversal y nunca expone rutas físicas.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final AppProperties appProperties;

    public StoredFileInfo store(MultipartFile file, ValidatedFileInfo validated, String sha256) {
        Path rootPath = getRootPath();
        LocalDate hoy = LocalDate.now();
        String yearDir = String.valueOf(hoy.getYear());
        String monthDir = String.format("%02d", hoy.getMonthValue());

        String nombreInterno = UUID.randomUUID() + "." + validated.extension();
        String rutaRelativa = yearDir + "/" + monthDir + "/" + nombreInterno;

        Path targetPath = resolveSafePath(rutaRelativa);
        try {
            Files.createDirectories(rootPath);
            Files.createDirectories(targetPath.getParent());

            if (Files.exists(targetPath)) {
                throw new StorageException("Colisión al generar nombre interno único para el archivo");
            }

            try (InputStream in = file.getInputStream();
                 var out = Files.newOutputStream(targetPath, java.nio.file.StandardOpenOption.CREATE_NEW)) {
                in.transferTo(out);
            }

            return new StoredFileInfo(
                    validated.nombreOriginalSanitizado(),
                    nombreInterno,
                    rutaRelativa,
                    validated.extension(),
                    validated.tipoMimeReal(),
                    validated.tamanoBytes(),
                    sha256
            );
        } catch (FileAlreadyExistsException ex) {
            throw new StorageException("El archivo interno ya existía en el repositorio", ex);
        } catch (IOException ex) {
            throw new StorageException("No se pudo guardar el archivo en el repositorio documental", ex);
        }
    }

    public Path resolveSafePath(String rutaRelativa) {
        if (rutaRelativa == null || rutaRelativa.isBlank()) {
            throw new BusinessRuleException("La ruta relativa del archivo es inválida");
        }
        if (rutaRelativa.indexOf('\0') >= 0
                || rutaRelativa.contains("\\")
                || rutaRelativa.contains(":")
                || rutaRelativa.startsWith("/")) {
            throw new BusinessRuleException("Ruta relativa insegura rechazada");
        }

        String[] segments = rutaRelativa.split("/");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new BusinessRuleException("Intento de path traversal rechazado");
            }
        }

        Path rootPath = getRootPath();
        Path resolved = rootPath.resolve(rutaRelativa).normalize();
        if (!resolved.startsWith(rootPath) || resolved.equals(rootPath)) {
            throw new BusinessRuleException("La ruta resuelta excede los límites del repositorio documental");
        }
        return resolved;
    }

    public Resource loadAsResource(String rutaRelativa) {
        Path filePath = resolveSafePath(rutaRelativa);
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath) || !Files.isReadable(filePath)) {
            throw new ResourceNotFoundException("El archivo físico del documento no se encuentra disponible");
        }
        return new FileSystemResource(filePath);
    }

    public String moveToQuarantine(String rutaRelativa) {
        Path source = resolveSafePath(rutaRelativa);
        Path quarantineRoot = getQuarantineRootPath();
        String quarantineRelative = rutaRelativa + ".quarantine";
        Path target = quarantineRoot.resolve(quarantineRelative).normalize();

        if (!target.startsWith(quarantineRoot)) {
            throw new StorageException("Ruta de cuarentena inválida");
        }

        try {
            Files.createDirectories(target.getParent());
            if (Files.exists(source)) {
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return quarantineRelative;
        } catch (IOException ex) {
            throw new StorageException("No se pudo mover el archivo infectado a cuarentena", ex);
        }
    }

    /**
     * Compensación segura: elimina únicamente un archivo recién creado cuyo registro en BD falló.
     */
    public void deleteSilently(String rutaRelativa) {
        if (rutaRelativa == null || rutaRelativa.isBlank()) {
            return;
        }
        try {
            Path path = resolveSafePath(rutaRelativa);
            Files.deleteIfExists(path);
        } catch (Exception ex) {
            log.warn("No se pudo eliminar archivo huérfano durante compensación ({}): {}",
                    rutaRelativa, ex.getMessage());
        }
    }

    public Path getRootPath() {
        return Paths.get(appProperties.getStorage().getBasePath()).toAbsolutePath().normalize();
    }

    public Path getQuarantineRootPath() {
        return Paths.get(appProperties.getStorage().getQuarantinePath()).toAbsolutePath().normalize();
    }
}
