package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.dto.ocr.OcrStatusResponse;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.repository.OcrResultadoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifica la disponibilidad de Tesseract, la carpeta tessdata y el modelo de idioma
 * configurado sin utilizar rutas físicas escritas en el código.
 */
@Service
@RequiredArgsConstructor
public class OcrHealthService {

    private final AppProperties appProperties;
    private final OcrResultadoRepository ocrResultadoRepository;

    @Transactional(readOnly = true)
    public OcrStatusResponse getStatus() {
        ConfigValidation validation = validateConfiguration();
        return new OcrStatusResponse(
                appProperties.getOcr().isEnabled(),
                validation.tesseractDisponible(),
                validation.ejecutableCliDisponible(),
                validation.tessdataDisponible(),
                appProperties.getOcr().getLanguage(),
                validation.idiomaDisponible(),
                validation.errores(),
                ocrResultadoRepository.countByEstado(EstadoOcr.PENDIENTE),
                ocrResultadoRepository.countByEstado(EstadoOcr.PROCESANDO),
                ocrResultadoRepository.countByEstado(EstadoOcr.COMPLETADO),
                ocrResultadoRepository.countByEstado(EstadoOcr.ERROR)
        );
    }

    public boolean isTesseractReady() {
        return appProperties.getOcr().isEnabled() && validateConfiguration().tesseractDisponible();
    }

    public void assertTesseractReady() {
        if (!appProperties.getOcr().isEnabled()) {
            throw new BusinessRuleException("El módulo OCR se encuentra deshabilitado por configuración");
        }
        ConfigValidation validation = validateConfiguration();
        if (!validation.tesseractDisponible()) {
            throw new BusinessRuleException(
                    "Motor OCR Tesseract no disponible: " + String.join("; ", validation.errores()));
        }
    }

    public Path getTessdataPath() {
        return Paths.get(appProperties.getOcr().getTessdataPath()).toAbsolutePath().normalize();
    }

    private ConfigValidation validateConfiguration() {
        AppProperties.Ocr cfg = appProperties.getOcr();
        List<String> errores = new ArrayList<>();

        boolean ejecutableCliDisponible = false;
        if (cfg.getTesseractExecutable() != null && !cfg.getTesseractExecutable().isBlank()) {
            Path exePath = Paths.get(cfg.getTesseractExecutable());
            ejecutableCliDisponible = Files.isRegularFile(exePath);
        }

        boolean tessdataDisponible = false;
        boolean idiomaDisponible = false;

        if (cfg.getTessdataPath() == null || cfg.getTessdataPath().isBlank()) {
            errores.add("No se ha configurado OCR_TESSDATA_PATH");
        } else {
            Path tessdata = Paths.get(cfg.getTessdataPath()).toAbsolutePath().normalize();
            tessdataDisponible = Files.isDirectory(tessdata);
            if (!tessdataDisponible) {
                errores.add("El directorio tessdata no existe: " + cfg.getTessdataPath());
            } else {
                String lang = cfg.getLanguage() != null ? cfg.getLanguage().trim() : "spa";
                Path trainedData = tessdata.resolve(lang + ".traineddata");
                idiomaDisponible = Files.isRegularFile(trainedData) && Files.isReadable(trainedData);
                if (!idiomaDisponible) {
                    errores.add("No se encontró el archivo de idioma " + lang + ".traineddata en tessdata");
                }
            }
        }

        boolean nativeLibPresent = verificarBibliotecaNativa();
        if (!nativeLibPresent) {
            errores.add("No se detectó la librería nativa de Tesseract/JNA");
        }

        boolean tesseractDisponible = tessdataDisponible && idiomaDisponible && nativeLibPresent;
        return new ConfigValidation(
                tesseractDisponible,
                ejecutableCliDisponible,
                tessdataDisponible,
                idiomaDisponible,
                errores
        );
    }

    private boolean verificarBibliotecaNativa() {
        try {
            Class.forName("net.sourceforge.tess4j.Tesseract");
            return true;
        } catch (ClassNotFoundException | LinkageError ex) {
            return false;
        }
    }

    private record ConfigValidation(
            boolean tesseractDisponible,
            boolean ejecutableCliDisponible,
            boolean tessdataDisponible,
            boolean idiomaDisponible,
            List<String> errores
    ) {
    }
}
