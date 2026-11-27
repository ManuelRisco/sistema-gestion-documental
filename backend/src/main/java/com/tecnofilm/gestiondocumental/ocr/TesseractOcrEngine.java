package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import net.sourceforge.tess4j.ITessAPI;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.Word;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Motor OCR basado en Tess4J / Tesseract configurado en idioma español (spa).
 * Crea una instancia de Tesseract por ejecución para garantizar seguridad en
 * hilos concurrentes
 * y aplica preprocesamiento adaptativo multicanal para fotos y capturas de baja
 * resolución.
 */
@Service
public class TesseractOcrEngine {

    private static final double FAST_PATH_CONFIDENCE = 86.0;
    private static final int FAST_PATH_MIN_ALNUM = 80;
    private static final double DENSE_FAST_PATH_CONFIDENCE = 82.5;
    private static final int DENSE_FAST_PATH_MIN_ALNUM = 350;
    private static final double ESCALATE_PSM4_CONFIDENCE = 80.0;
    private static final int ESCALATE_PSM4_MIN_ALNUM = 100;
    private static final double GRAY_ACCEPTABLE_THRESHOLD = 78.0;
    private static final float RESCUE_MIN_CONFIDENCE = 75.0f;
    private static final int RESCUE_MIN_ALNUM = 2;

    private final AppProperties appProperties;
    private final OcrHealthService ocrHealthService;
    private final OcrImagePreprocessor imagePreprocessor;

    @Autowired
    public TesseractOcrEngine(
            AppProperties appProperties,
            OcrHealthService ocrHealthService,
            OcrImagePreprocessor imagePreprocessor) {
        this.appProperties = appProperties;
        this.ocrHealthService = ocrHealthService;
        this.imagePreprocessor = imagePreprocessor;
    }

    public TesseractOcrEngine(AppProperties appProperties, OcrHealthService ocrHealthService) {
        this(appProperties, ocrHealthService, new OcrImagePreprocessor());
    }

    public OcrExtractionResult recognizeImageFile(Path imagePath) {
        ocrHealthService.assertTesseractReady();
        AppProperties.Ocr cfg = appProperties.getOcr();
        int exifOrientation = imagePreprocessor.readExifOrientation(imagePath);

        try (ImageInputStream iis = ImageIO.createImageInputStream(imagePath.toFile())) {
            if (iis == null) {
                throw new BusinessRuleException("No se pudo abrir la imagen para reconocimiento OCR");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw new BusinessRuleException("Formato de imagen no soportado por ImageIO para OCR");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, false, true);
                int totalPages = reader.getNumImages(true);
                int pagesToProcess = Math.min(totalPages, Math.max(1, cfg.getMaxPages()));

                StringBuilder textBuilder = new StringBuilder();
                double sumConfidence = 0;
                int confidencePages = 0;

                for (int i = 0; i < pagesToProcess; i++) {
                    BufferedImage raw = reader.read(i);
                    BufferedImage oriented = null;
                    try {
                        oriented = (raw != null && exifOrientation > 1)
                                ? imagePreprocessor.applyExifOrientation(raw, exifOrientation)
                                : raw;
                        PageOcrOutput pageResult = recognizeBufferedImage(oriented);
                        if (!pageResult.text().isBlank()) {
                            if (!textBuilder.isEmpty()) {
                                textBuilder.append("\n\n");
                            }
                            textBuilder.append(pageResult.text());
                        }
                        if (pageResult.confidence() != null) {
                            sumConfidence += pageResult.confidence();
                            confidencePages++;
                        }
                    } finally {
                        if (oriented != null && oriented != raw) {
                            oriented.flush();
                        }
                        if (raw != null) {
                            raw.flush();
                        }
                    }
                }

                BigDecimal avgConfidence = confidencePages > 0
                        ? BigDecimal.valueOf(sumConfidence / confidencePages).setScale(2, RoundingMode.HALF_UP)
                        : null;

                return new OcrExtractionResult(
                        textBuilder.toString().trim(),
                        MetodoExtraccionOcr.OCR_TESSERACT,
                        pagesToProcess,
                        avgConfidence);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new StorageException("Error leyendo imagen para procesamiento OCR", ex);
        }
    }

    public PageOcrOutput recognizeBufferedImage(BufferedImage inputImage) {
        ocrHealthService.assertTesseractReady();
        if (inputImage == null) {
            return new PageOcrOutput("", null);
        }

        OcrImagePreprocessor.PreprocessedCandidates candidates = imagePreprocessor.preprocessForOcr(
                inputImage,
                appProperties.getOcr().getMaxImageDimensionPx());
        if (candidates == null) {
            return new PageOcrOutput("", null);
        }

        try {
            OcrCandidate psm6Gray = runCandidatePass(candidates.enhancedGray(), 6);
            if (isFastPathPass(psm6Gray)) {
                return new PageOcrOutput(reconstructLinesFromWords(psm6Gray.words()), psm6Gray.confidence());
            }

            List<OcrCandidate> evaluated = new ArrayList<>();
            evaluated.add(psm6Gray);
            evaluated.add(runCandidatePass(candidates.enhancedGray(), 3));

            OcrCandidate bestSoFar = selectBestCandidate(evaluated);
            if (bestSoFar.confidence() == null
                    || bestSoFar.confidence() < ESCALATE_PSM4_CONFIDENCE
                    || bestSoFar.alnumChars() < ESCALATE_PSM4_MIN_ALNUM) {
                evaluated.add(runCandidatePass(candidates.enhancedGray(), 4));
            }

            double bestGrayConf = evaluated.stream()
                    .map(OcrCandidate::confidence)
                    .filter(c -> c != null)
                    .mapToDouble(Double::doubleValue)
                    .max()
                    .orElse(0.0);
            int maxGrayAlnum = evaluated.stream()
                    .mapToInt(OcrCandidate::alnumChars)
                    .max()
                    .orElse(0);

            if (bestGrayConf < GRAY_ACCEPTABLE_THRESHOLD || maxGrayAlnum < FAST_PATH_MIN_ALNUM) {
                BufferedImage binary = candidates.adaptiveBinary();
                evaluated.add(runCandidatePass(binary, 6));
                evaluated.add(runCandidatePass(binary, 4));
            }

            OcrCandidate best = selectBestCandidate(evaluated);
            List<Word> merged = complementMissingRegions(best, evaluated);
            WordStats finalStats = computeWordStats(merged);
            return new PageOcrOutput(reconstructLinesFromWords(merged), finalStats.confidence());
        } finally {
            candidates.flushAll();
        }
    }

    private OcrCandidate selectBestCandidate(List<OcrCandidate> candidates) {
        int maxAlnum = candidates.stream().mapToInt(OcrCandidate::alnumChars).max().orElse(0);
        OcrCandidate best = candidates.getFirst();
        double bestScore = computeRelativeScore(best, maxAlnum);
        for (int i = 1; i < candidates.size(); i++) {
            OcrCandidate current = candidates.get(i);
            double score = computeRelativeScore(current, maxAlnum);
            if (score > bestScore) {
                bestScore = score;
                best = current;
            }
        }
        return best;
    }

    private double computeRelativeScore(OcrCandidate candidate, int maxAlnum) {
        Double conf = candidate.confidence();
        if (conf == null) {
            return -1.0;
        }
        if (candidate.alnumChars() <= 0 || maxAlnum <= 0) {
            return conf * 0.1;
        }
        double relCoverage = 0.35 + 0.65 * ((double) candidate.alnumChars() / maxAlnum);
        return conf * relCoverage;
    }

    private OcrCandidate runCandidatePass(BufferedImage image, int psm) {
        Tesseract tesseract = buildTesseractInstance(psm);
        List<Word> words = tesseract.getWords(image, ITessAPI.TessPageIteratorLevel.RIL_WORD);
        if (words == null || words.isEmpty()) {
            return new OcrCandidate(image, List.of(), null, 0);
        }

        WordStats stats = computeWordStats(words);
        return new OcrCandidate(image, words, stats.confidence(), stats.alnumWeight());
    }

    private WordStats computeWordStats(List<Word> words) {
        if (words == null || words.isEmpty()) {
            return new WordStats(null, 0);
        }

        double weightedSum = 0.0;
        int alnumWeight = 0;
        double unweightedSum = 0.0;
        int unweightedCount = 0;

        for (Word word : words) {
            if (word == null) {
                continue;
            }
            float conf = word.getConfidence();
            if (Float.isNaN(conf) || conf < 0.0f || conf > 100.0f) {
                continue;
            }
            unweightedSum += conf;
            unweightedCount++;

            int alnum = countAlphanumeric(word.getText());
            if (alnum > 0) {
                weightedSum += (double) conf * alnum;
                alnumWeight += alnum;
            }
        }

        Double confidence = null;
        if (alnumWeight > 0) {
            confidence = weightedSum / alnumWeight;
        } else if (unweightedCount > 0) {
            confidence = unweightedSum / unweightedCount;
        }
        return new WordStats(confidence, alnumWeight);
    }

    private List<Word> complementMissingRegions(OcrCandidate best, List<OcrCandidate> evaluated) {
        List<Word> merged = new ArrayList<>(best.words());
        List<Rectangle> occupiedBoxes = new ArrayList<>(best.words().size());

        for (Word word : best.words()) {
            if (word == null || word.getText() == null || word.getText().isBlank()) {
                continue;
            }
            Rectangle box = word.getBoundingBox();
            if (box != null && box.width > 0 && box.height > 0 && countAlphanumeric(word.getText()) > 0) {
                occupiedBoxes.add(box);
            }
        }

        for (OcrCandidate other : evaluated) {
            if (other == best || other.sourceImage() != best.sourceImage()) {
                continue;
            }
            for (Word candidateWord : other.words()) {
                if (candidateWord == null || candidateWord.getText() == null) {
                    continue;
                }
                String txt = candidateWord.getText().trim();
                Rectangle box = candidateWord.getBoundingBox();
                float conf = candidateWord.getConfidence();
                if (txt.isEmpty() || box == null || box.width <= 0 || box.height <= 0) {
                    continue;
                }
                if (countAlphanumeric(txt) < RESCUE_MIN_ALNUM
                        || Float.isNaN(conf)
                        || conf < RESCUE_MIN_CONFIDENCE
                        || conf > 100.0f) {
                    continue;
                }
                boolean intersects = false;
                for (Rectangle occupied : occupiedBoxes) {
                    if (occupied.intersects(box)) {
                        intersects = true;
                        break;
                    }
                }
                if (!intersects) {
                    merged.add(candidateWord);
                    occupiedBoxes.add(box);
                }
            }
        }
        return merged;
    }

    private String reconstructLinesFromWords(List<Word> words) {
        List<WordEntry> rawEntries = new ArrayList<>(words.size());
        List<Integer> alnumHeights = new ArrayList<>();

        for (Word word : words) {
            if (word == null || word.getText() == null) {
                continue;
            }
            String token = word.getText().replaceAll("[ \\t\\r\\n]+", " ").trim();
            Rectangle box = word.getBoundingBox();
            if (token.isEmpty() || box == null || box.width <= 0 || box.height <= 0) {
                continue;
            }
            int alnum = countAlphanumeric(token);
            if (alnum > 0) {
                alnumHeights.add(box.height);
            }
            double midY = box.y + (box.height / 2.0);
            rawEntries.add(new WordEntry(token, alnum, box, midY));
        }

        if (rawEntries.isEmpty()) {
            return "";
        }

        double medianH = 20.0;
        if (!alnumHeights.isEmpty()) {
            alnumHeights.sort(Integer::compareTo);
            medianH = alnumHeights.get(alnumHeights.size() / 2);
        }

        List<WordEntry> filtered = new ArrayList<>(rawEntries.size());
        for (WordEntry entry : rawEntries) {
            Rectangle box = entry.box();
            boolean extremeBorderArtifact = entry.alnum() == 0
                    && (box.height > medianH * 4.0 || (box.width > medianH * 12.0 && box.height <= 4));
            if (!extremeBorderArtifact) {
                filtered.add(entry);
            }
        }

        if (filtered.isEmpty()) {
            return "";
        }

        filtered.sort(Comparator.comparingDouble(WordEntry::midY)
                .thenComparingInt(e -> e.box().x));

        StringBuilder result = new StringBuilder();
        List<WordEntry> currentRow = new ArrayList<>();
        double sumMidY = 0.0;
        double sumHeight = 0.0;

        for (WordEntry entry : filtered) {
            if (currentRow.isEmpty()) {
                currentRow.add(entry);
                sumMidY = entry.midY();
                sumHeight = entry.box().height;
                continue;
            }
            double lineAvgMidY = sumMidY / currentRow.size();
            double lineAvgH = sumHeight / currentRow.size();
            double tolerance = Math.max(Math.min(lineAvgH, medianH) * 0.58, 6.0);

            if (Math.abs(entry.midY() - lineAvgMidY) <= tolerance) {
                currentRow.add(entry);
                sumMidY += entry.midY();
                sumHeight += entry.box().height;
            } else {
                appendVisualRow(result, currentRow);
                currentRow.clear();
                currentRow.add(entry);
                sumMidY = entry.midY();
                sumHeight = entry.box().height;
            }
        }
        appendVisualRow(result, currentRow);
        return result.toString().trim();
    }

    private void appendVisualRow(StringBuilder out, List<WordEntry> row) {
        if (row.isEmpty()) {
            return;
        }
        row.sort(Comparator.comparingInt(e -> e.box().x));
        StringBuilder line = new StringBuilder();
        for (WordEntry entry : row) {
            if (!line.isEmpty()) {
                line.append(' ');
            }
            line.append(entry.text());
        }
        String cleaned = line.toString().replaceAll("[ \\t]+", " ").trim();
        if (!cleaned.isEmpty()) {
            if (!out.isEmpty()) {
                out.append('\n');
            }
            out.append(cleaned);
        }
    }

    private boolean isFastPathPass(OcrCandidate candidate) {
        Double conf = candidate.confidence();
        if (conf == null) {
            return false;
        }
        int alnum = candidate.alnumChars();
        return (conf >= FAST_PATH_CONFIDENCE && alnum >= FAST_PATH_MIN_ALNUM)
                || (conf >= DENSE_FAST_PATH_CONFIDENCE && alnum >= DENSE_FAST_PATH_MIN_ALNUM);
    }

    private int countAlphanumeric(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                count++;
            }
        }
        return count;
    }

    private Tesseract buildTesseractInstance(int psm) {
        AppProperties.Ocr cfg = appProperties.getOcr();
        Tesseract tesseract = new Tesseract();
        tesseract.setDatapath(ocrHealthService.getTessdataPath().toString());
        tesseract.setLanguage(cfg.getLanguage());
        tesseract.setOcrEngineMode(1);
        tesseract.setPageSegMode(psm);
        tesseract.setVariable("user_defined_dpi", String.valueOf(Math.max(150, cfg.getDpi())));
        tesseract.setVariable("preserve_interword_spaces", "1");
        return tesseract;
    }

    private record WordEntry(String text, int alnum, Rectangle box, double midY) {
    }

    private record WordStats(Double confidence, int alnumWeight) {
    }

    private record OcrCandidate(
            BufferedImage sourceImage,
            List<Word> words,
            Double confidence,
            int alnumChars) {
    }

    public record PageOcrOutput(String text, Double confidence) {
    }
}
