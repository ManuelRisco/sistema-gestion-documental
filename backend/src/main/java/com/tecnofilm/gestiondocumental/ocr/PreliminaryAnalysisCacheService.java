package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.OcrAnalisisPreliminar;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import com.tecnofilm.gestiondocumental.repository.OcrAnalisisPreliminarRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.storage.FileStorageService;
import com.tecnofilm.gestiondocumental.storage.ValidatedFileInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Administra almacenamiento temporal protegido de análisis preliminar y la persistencia
 * directa en MariaDB de los resultados preliminares OCR vinculados por (analysisId, usuario, sha256)
 * sin mantener resultados en memoria RAM.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PreliminaryAnalysisCacheService {

    private final AppProperties appProperties;
    private final FileStorageService fileStorageService;
    private final OcrAnalisisPreliminarRepository analisisRepository;
    private final UsuarioRepository usuarioRepository;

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

    /**
     * Busca un escaneo preliminar previo válido en MariaDB para el mismo usuario y SHA-256.
     * Si el análisis previo ya fue consumido al registrar un documento, crea una nueva entrada
     * no consumida reutilizando el texto ya extraído para el nuevo flujo de registro.
     */
    @Transactional
    public Optional<ReusableAnalysis> findReusableForAnalysis(
            Usuario owner,
            String sha256,
            String nombreOriginal,
            String tipoMime
    ) {
        if (owner == null || owner.getId() == null || sha256 == null || sha256.isBlank()) {
            return Optional.empty();
        }
        String normalizedSha = normalizeSha(sha256);
        Optional<OcrAnalisisPreliminar> existingOpt = analisisRepository
                .findFirstByUsuarioIdAndSha256OrderByCreadoEnDesc(owner.getId(), normalizedSha);
        if (existingOpt.isEmpty()) {
            return Optional.empty();
        }

        OcrAnalisisPreliminar existing = existingOpt.get();
        if (!isReusableExtraction(existing)) {
            return Optional.empty();
        }

        OcrExtractionResult extractionResult = toExtractionResult(existing);
        if (!Boolean.TRUE.equals(existing.getConsumido())) {
            return Optional.of(new ReusableAnalysis(existing.getAnalysisId(), extractionResult));
        }

        OcrAnalisisPreliminar cloned = OcrAnalisisPreliminar.builder()
                .analysisId(UUID.randomUUID().toString())
                .usuario(owner)
                .sha256(normalizedSha)
                .nombreOriginal(truncate(nombreOriginal, 255))
                .tipoMime(truncate(tipoMime, 120))
                .metodoExtraccion(existing.getMetodoExtraccion())
                .textoExtraido(existing.getTextoExtraido())
                .paginasProcesadas(existing.getPaginasProcesadas())
                .confianzaPromedio(existing.getConfianzaPromedio())
                .consumido(Boolean.FALSE)
                .build();
        OcrAnalisisPreliminar saved = analisisRepository.save(cloned);
        return Optional.of(new ReusableAnalysis(saved.getAnalysisId(), extractionResult));
    }

    @Transactional
    public String registerResult(Long ownerUserId, String sha256, OcrExtractionResult extractionResult) {
        if (ownerUserId == null) {
            return null;
        }
        Usuario owner = usuarioRepository.getReferenceById(ownerUserId);
        return registerResult(owner, sha256, null, null, extractionResult);
    }

    @Transactional
    public String registerResult(
            Usuario owner,
            String sha256,
            String nombreOriginal,
            String tipoMime,
            OcrExtractionResult extractionResult
    ) {
        if (owner == null || owner.getId() == null || sha256 == null || sha256.isBlank() || extractionResult == null) {
            return null;
        }

        String analysisId = UUID.randomUUID().toString();
        OcrAnalisisPreliminar entity = OcrAnalisisPreliminar.builder()
                .analysisId(analysisId)
                .usuario(owner)
                .sha256(normalizeSha(sha256))
                .nombreOriginal(truncate(nombreOriginal, 255))
                .tipoMime(truncate(tipoMime, 120))
                .metodoExtraccion(extractionResult.metodoExtraccion() != null
                        ? extractionResult.metodoExtraccion()
                        : MetodoExtraccionOcr.NINGUNO)
                .textoExtraido(extractionResult.textoExtraido())
                .paginasProcesadas(Math.max(0, extractionResult.paginasProcesadas()))
                .confianzaPromedio(extractionResult.confianzaPromedio())
                .consumido(Boolean.FALSE)
                .build();
        analisisRepository.save(entity);
        return analysisId;
    }

    @Transactional
    public Optional<OcrExtractionResult> consumeIfMatches(String analysisId, Long ownerUserId, String sha256) {
        return consumeIfMatches(analysisId, ownerUserId, sha256, null);
    }

    /**
     * Consume un análisis preliminar persistido en MariaDB verificando usuario y SHA-256.
     * Si no se recibió analysisId (por ejemplo, tras recargar navegador o reiniciar sesión),
     * busca el último análisis no consumido para el mismo usuario y SHA-256.
     */
    @Transactional
    public Optional<OcrExtractionResult> consumeIfMatches(
            String analysisId,
            Long ownerUserId,
            String sha256,
            Documento documento
    ) {
        if (ownerUserId == null || sha256 == null || sha256.isBlank()) {
            return Optional.empty();
        }
        String normalizedSha = normalizeSha(sha256);

        Optional<OcrAnalisisPreliminar> entryOpt;
        if (analysisId != null && !analysisId.isBlank()) {
            entryOpt = analisisRepository
                    .findByAnalysisIdAndUsuarioIdAndConsumidoFalse(analysisId.trim(), ownerUserId)
                    .filter(entry -> entry.getSha256() != null && entry.getSha256().equalsIgnoreCase(normalizedSha));
        } else {
            entryOpt = analisisRepository
                    .findFirstByUsuarioIdAndSha256AndConsumidoFalseOrderByCreadoEnDesc(ownerUserId, normalizedSha);
        }

        if (entryOpt.isEmpty()) {
            return Optional.empty();
        }

        OcrAnalisisPreliminar entry = entryOpt.get();
        entry.setConsumido(Boolean.TRUE);
        entry.setConsumidoEn(LocalDateTime.now());
        entry.setDocumento(documento);
        analisisRepository.save(entry);
        return Optional.of(toExtractionResult(entry));
    }

    @Scheduled(fixedDelayString = "${app.ocr.analysis-cleanup-interval-ms:300000}")
    @Transactional
    public void cleanupExpired() {
        cleanupOrphanTempFiles();
        int retentionDays = appProperties.getOcr().getAnalysisRetentionDays();
        if (retentionDays > 0) {
            LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
            int deleted = analisisRepository.deleteUnconsumedOlderThan(cutoff);
            if (deleted > 0) {
                log.info("Limpieza de {} análisis preliminares OCR no consumidos anteriores a {} días",
                        deleted, retentionDays);
            }
        }
    }

    public Path getTempRootPath() {
        return Paths.get(appProperties.getStorage().getTempAnalysisPath()).toAbsolutePath().normalize();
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

    private boolean isReusableExtraction(OcrAnalisisPreliminar entry) {
        return entry.getMetodoExtraccion() != null
                && entry.getMetodoExtraccion() != MetodoExtraccionOcr.NINGUNO
                && entry.getTextoExtraido() != null
                && !entry.getTextoExtraido().isBlank();
    }

    private OcrExtractionResult toExtractionResult(OcrAnalisisPreliminar entry) {
        return new OcrExtractionResult(
                entry.getTextoExtraido() != null ? entry.getTextoExtraido() : "",
                entry.getMetodoExtraccion() != null ? entry.getMetodoExtraccion() : MetodoExtraccionOcr.NINGUNO,
                entry.getPaginasProcesadas() != null ? entry.getPaginasProcesadas() : 0,
                entry.getConfianzaPromedio()
        );
    }

    private String normalizeSha(String sha256) {
        return sha256.trim().toLowerCase(Locale.ROOT);
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    public record ReusableAnalysis(String analysisId, OcrExtractionResult extractionResult) {
    }
}
