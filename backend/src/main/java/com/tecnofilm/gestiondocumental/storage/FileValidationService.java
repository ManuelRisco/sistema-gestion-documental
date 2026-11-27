package com.tecnofilm.gestiondocumental.storage;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import lombok.RequiredArgsConstructor;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Valida archivos subidos comprobando extensión permitida, nombre seguro, tamaño,
 * MIME real mediante Apache Tika (magic bytes), correspondencia extensión-contenido
 * y protección contra zip-bombs en documentos OOXML (DOCX/XLSX).
 */
@Service
@RequiredArgsConstructor
public class FileValidationService {

    private static final Set<String> EXTENSIONES_PERMITIDAS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "jpg", "jpeg", "png", "tiff", "tif"
    );

    private static final Set<String> MIME_PROHIBIDOS = Set.of(
            "text/html",
            "application/xhtml+xml",
            "application/javascript",
            "text/javascript",
            "image/svg+xml",
            "application/x-msdownload",
            "application/x-dosexec",
            "application/x-executable",
            "application/x-elf",
            "application/x-sh",
            "application/x-bat",
            "application/java-archive",
            "application/x-mach-binary"
    );

    private static final Map<String, String> MIME_CANONICO_POR_EXTENSION = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"),
            Map.entry("tiff", "image/tiff"),
            Map.entry("tif", "image/tiff")
    );

    private final AppProperties appProperties;
    private final Tika tika = new Tika();

    public ValidatedFileInfo validate(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new BusinessRuleException("El archivo es obligatorio y no puede estar vacío");
        }

        long maxBytes = appProperties.getStorage().getMaxFileSizeMb() * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new BusinessRuleException(
                    "El archivo excede el tamaño máximo permitido de " + appProperties.getStorage().getMaxFileSizeMb() + " MB");
        }

        String nombreSanitizado = sanitizeOriginalFilename(file.getOriginalFilename());
        String extension = extractExtension(nombreSanitizado);
        if (!EXTENSIONES_PERMITIDAS.contains(extension)) {
            throw new BusinessRuleException("Extensión de archivo no permitida: ." + extension);
        }

        String detectedMime = detectMimeByContent(file);
        if (MIME_PROHIBIDOS.contains(detectedMime) || detectedMime.startsWith("text/html")) {
            throw new BusinessRuleException("Tipo de contenido potencialmente peligroso o no permitido: " + detectedMime);
        }

        String mimeCanonico = verifyExtensionMatchesContent(extension, detectedMime, file);
        String extensionNormalizada = "tif".equals(extension) ? "tiff" : extension;

        return new ValidatedFileInfo(
                nombreSanitizado,
                extensionNormalizada,
                mimeCanonico,
                file.getSize()
        );
    }

    public String sanitizeOriginalFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            throw new BusinessRuleException("El nombre del archivo es obligatorio");
        }
        if (rawFilename.indexOf('\0') >= 0
                || rawFilename.contains("..")
                || rawFilename.contains("/")
                || rawFilename.contains("\\")
                || rawFilename.contains(":")) {
            throw new BusinessRuleException("El nombre del archivo contiene caracteres o rutas no permitidas");
        }
        String cleaned = rawFilename.trim().replaceAll("[\\p{Cntrl}]", "");
        if (cleaned.isEmpty() || cleaned.length() > 255) {
            throw new BusinessRuleException("El nombre del archivo no es válido o excede 255 caracteres");
        }
        return cleaned;
    }

    private String extractExtension(String filename) {
        int lastDot = filename.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == filename.length() - 1) {
            throw new BusinessRuleException("El archivo debe tener una extensión válida");
        }
        return filename.substring(lastDot + 1).toLowerCase(Locale.ROOT);
    }

    private String detectMimeByContent(MultipartFile file) {
        try (InputStream is = new BufferedInputStream(file.getInputStream())) {
            String detected = tika.detect(is);
            return detected != null ? detected.toLowerCase(Locale.ROOT) : "application/octet-stream";
        } catch (IOException ex) {
            throw new StorageException("No se pudo inspeccionar el contenido real del archivo", ex);
        }
    }

    private String verifyExtensionMatchesContent(String extension, String detectedMime, MultipartFile file) {
        String esperado = MIME_CANONICO_POR_EXTENSION.get(extension);

        return switch (extension) {
            case "pdf" -> {
                if (!"application/pdf".equals(detectedMime)) {
                    throw new BusinessRuleException(
                            "El contenido del archivo no corresponde a un PDF válido (detectado: " + detectedMime + ")");
                }
                yield esperado;
            }
            case "jpg", "jpeg" -> {
                if (!"image/jpeg".equals(detectedMime)) {
                    throw new BusinessRuleException(
                            "El contenido del archivo no corresponde a una imagen JPEG válida (detectado: " + detectedMime + ")");
                }
                yield esperado;
            }
            case "png" -> {
                if (!"image/png".equals(detectedMime)) {
                    throw new BusinessRuleException(
                            "El contenido del archivo no corresponde a una imagen PNG válida (detectado: " + detectedMime + ")");
                }
                yield esperado;
            }
            case "tiff", "tif" -> {
                if (!"image/tiff".equals(detectedMime)) {
                    throw new BusinessRuleException(
                            "El contenido del archivo no corresponde a una imagen TIFF válida (detectado: " + detectedMime + ")");
                }
                yield esperado;
            }
            case "doc" -> {
                if (!"application/msword".equals(detectedMime)
                        && !"application/x-tika-msoffice".equals(detectedMime)) {
                    throw new BusinessRuleException(
                            "El contenido del archivo no corresponde a un documento DOC válido (detectado: " + detectedMime + ")");
                }
                yield esperado;
            }
            case "xls" -> {
                if (!"application/vnd.ms-excel".equals(detectedMime)
                        && !"application/x-tika-msoffice".equals(detectedMime)) {
                    throw new BusinessRuleException(
                            "El contenido del archivo no corresponde a una hoja XLS válida (detectado: " + detectedMime + ")");
                }
                yield esperado;
            }
            case "docx" -> {
                validateOoxmlPackage(file, detectedMime, esperado, "word/document.xml");
                yield esperado;
            }
            case "xlsx" -> {
                validateOoxmlPackage(file, detectedMime, esperado, "xl/workbook.xml");
                yield esperado;
            }
            default -> throw new BusinessRuleException("Formato no soportado: " + extension);
        };
    }

    private void validateOoxmlPackage(
            MultipartFile file,
            String detectedMime,
            String expectedOoxmlMime,
            String requiredInternalEntry
    ) {
        boolean isZipOrOoxml = "application/zip".equals(detectedMime)
                || "application/x-tika-ooxml".equals(detectedMime)
                || expectedOoxmlMime.equals(detectedMime);

        if (!isZipOrOoxml) {
            throw new BusinessRuleException(
                    "El contenido del archivo no corresponde al formato Office OOXML esperado (detectado: " + detectedMime + ")");
        }

        long maxUncompressed = appProperties.getStorage().getMaxZipUncompressedMb() * 1024L * 1024L;
        int maxEntries = appProperties.getStorage().getMaxZipEntries();
        int maxRatio = appProperties.getStorage().getMaxZipRatio();

        boolean hasContentTypes = false;
        boolean hasRequiredEntry = false;
        int entryCount = 0;
        long totalUncompressed = 0;

        byte[] buffer = new byte[4096];
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(file.getInputStream()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > maxEntries) {
                    throw new BusinessRuleException("El documento comprimido excede el máximo de entradas permitido");
                }
                String entryName = entry.getName();
                if (entryName != null && (entryName.contains("..") || entryName.startsWith("/") || entryName.startsWith("\\"))) {
                    throw new BusinessRuleException("El archivo comprimido contiene rutas internas inseguras");
                }
                if ("[Content_Types].xml".equals(entryName)) {
                    hasContentTypes = true;
                }
                if (requiredInternalEntry.equals(entryName)) {
                    hasRequiredEntry = true;
                }

                long entryBytes = 0;
                int read;
                while ((read = zis.read(buffer)) != -1) {
                    entryBytes += read;
                    totalUncompressed += read;
                    if (totalUncompressed > maxUncompressed) {
                        throw new BusinessRuleException(
                                "El documento excede el tamaño descomprimido máximo permitido (protección zip-bomb)");
                    }
                }
                long compressed = entry.getCompressedSize();
                if (compressed > 0 && entryBytes / compressed > maxRatio) {
                    throw new BusinessRuleException(
                            "Relación de compresión sospechosa detectada en el archivo Office");
                }
                zis.closeEntry();
            }
        } catch (BusinessRuleException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessRuleException("El archivo OOXML está corrupto o no es un paquete ZIP válido");
        }

        if (!hasContentTypes || !hasRequiredEntry) {
            throw new BusinessRuleException(
                    "El archivo no contiene la estructura interna válida del formato Office declarado");
        }
    }
}
