package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import com.tecnofilm.gestiondocumental.storage.FileStorageService;
import com.tecnofilm.gestiondocumental.storage.ValidatedFileInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Administra almacenamiento temporal protegido de análisis preliminar y caché acotado
 * en memoria vinculado por (analysisId, userId, sha256) para evitar doble ejecución OCR.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PreliminaryAnalysisCacheService {

    private final AppProperties appProperties;
    private final FileStorageService fileStorageService;
    private final Map<String, CachedOcrAnalysis> cache = new ConcurrentHashMap<>();

    public Path storeTempFile(MultipartFile file, ValidatedFileInfo validated) {
        Path tempRoot = getTempRootPath();
        String tempFilename = UUID.randomUUID() + "." + validated.extension();
        Path targetPath = tempRoot.resolve(tempFilename).normalize();
        if (!targetPath.startsWith(tempRoot) || targetPath.equals(tempRoot)) {
            throw new StorageException("Ruta temporal de análisis inválida");
        }

        try {
            Files.createDirectories(tempRoot);
            try (InputStream in = file.getInputStream();
                 var out = Files.newOutputStream(targetPath, StandardOpenOption.CREATE_NEW)) {
                in.transferTo(out);
            }
            return targetPath;
        } catch (IOException ex) {
            throw new StorageException("No se pudo almacenar temporalmente el archivo para análisis", ex);
        }
    }

    public void deleteTempFileSilently(Path tempPath) {
        if (tempPath == null) {
            return;
        }
        try {
            Path tempRoot = getTempRootPath();
            Path normalized = tempPath.toAbsolutePath().normalize();
            if (normalized.startsWith(tempRoot)) {
                Files.deleteIfExists(normalized);
            }
        } catch (Exception ex) {
            log.warn("No se pudo eliminar archivo temporal de análisis: {}", ex.getMessage());
        }
    }

    public String moveTempFileToQuarantine(Path tempPath, String sanitizedName) {
        Path quarantineRoot = fileStorageService.getQuarantineRootPath();
        String targetName = "analisis_" + UUID.randomUUID() + "_" + sanitizedName + ".quarantine";
        Path target = quarantineRoot.resolve(targetName).normalize();
        if (!target.startsWith(quarantineRoot)) {
            throw new StorageException("Ruta de cuarentena inválida");
        }
        try {
            Files.createDirectories(quarantineRoot);
            if (tempPath != null && Files.exists(tempPath)) {
                Files.move(tempPath, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return targetName;
        } catch (IOException ex) {
            throw new StorageException("No se pudo aislar el archivo temporal infectado en cuarentena", ex);
        }
    }

    public String registerResult(Long ownerUserId, String sha256, OcrExtractionResult extractionResult) {
        if (ownerUserId == null || sha256 == null || sha256.isBlank() || extractionResult == null) {
            return null;
        }
        evictExpiredCacheEntries();
        enforceMaxCapacity();

        long ttlMinutes = Math.max(1, appProperties.getOcr().getAnalysisTtlMinutes());
        Instant now = Instant.now();
        String analysisId = UUID.randomUUID().toString();
        cache.put(
                analysisId,
                new CachedOcrAnalysis(
                        analysisId,
                        ownerUserId,
                        sha256,
                        extractionResult,
                        now,
                        now.plus(Duration.ofMinutes(ttlMinutes))
                )
        );
        return analysisId;
    }

    public Optional<OcrExtractionResult> consumeIfMatches(String analysisId, Long ownerUserId, String sha256) {
        if (analysisId == null || analysisId.isBlank() || ownerUserId == null || sha256 == null || sha256.isBlank()) {
            return Optional.empty();
        }
        CachedOcrAnalysis entry = cache.remove(analysisId.trim());
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt().isBefore(Instant.now())) {
            return Optional.empty();
        }
        if (!Objects.equals(entry.ownerUserId(), ownerUserId)
                || !entry.sha256().equalsIgnoreCase(sha256)) {
            return Optional.empty();
        }
        return Optional.of(entry.extractionResult());
    }

    @Scheduled(fixedDelayString = "${app.ocr.analysis-cleanup-interval-ms:300000}")
    public void cleanupExpired() {
        evictExpiredCacheEntries();
        cleanupOrphanTempFiles();
    }

    public Path getTempRootPath() {
        return Paths.get(appProperties.getStorage().getTempAnalysisPath()).toAbsolutePath().normalize();
    }

    int getCacheSize() {
        return cache.size();
    }

    private void evictExpiredCacheEntries() {
        Instant now = Instant.now();
        cache.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
    }

    private void enforceMaxCapacity() {
        int maxEntries = Math.max(10, appProperties.getOcr().getAnalysisMaxCacheEntries());
        while (cache.size() >= maxEntries) {
            Optional<String> oldestKey = cache.values().stream()
                    .min(Comparator.comparing(CachedOcrAnalysis::createdAt))
                    .map(CachedOcrAnalysis::analysisId);
            if (oldestKey.isEmpty()) {
                break;
            }
            cache.remove(oldestKey.get());
        }
    }

    private void cleanupOrphanTempFiles() {
        Path tempRoot = getTempRootPath();
        if (!Files.exists(tempRoot) || !Files.isDirectory(tempRoot)) {
            return;
        }
        long ttlMinutes = Math.max(10, appProperties.getOcr().getAnalysisTtlMinutes());
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(ttlMinutes));

        try (Stream<Path> files = Files.list(tempRoot)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                try {
                    if (Files.getLastModifiedTime(file).toInstant().isBefore(cutoff)) {
                        Files.deleteIfExists(file);
                    }
                } catch (IOException ex) {
                    log.warn("Error limpiando archivo temporal expirado: {}", ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("No se pudo explorar directorio temporal de análisis: {}", ex.getMessage());
        }
    }

    private record CachedOcrAnalysis(
            String analysisId,
            Long ownerUserId,
            String sha256,
            OcrExtractionResult extractionResult,
            Instant createdAt,
            Instant expiresAt
    ) {
    }
}
