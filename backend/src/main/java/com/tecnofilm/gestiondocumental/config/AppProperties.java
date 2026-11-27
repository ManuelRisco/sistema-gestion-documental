package com.tecnofilm.gestiondocumental.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Propiedades de configuración corporativa de Tecnofilm cargadas desde el entorno.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Cors cors = new Cors();
    private Storage storage = new Storage();
    private Antivirus antivirus = new Antivirus();
    private Ocr ocr = new Ocr();
    private Security security = new Security();

    @Getter
    @Setter
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:4200"));
    }

    @Getter
    @Setter
    public static class Storage {
        private String basePath = "C:/tecnofilm/documentos";
        private String quarantinePath = "C:/tecnofilm/documentos/_cuarentena";
        private String tempAnalysisPath = "C:/tecnofilm/documentos/_tmp_analisis";
        private int maxFileSizeMb = 25;
        private int maxZipUncompressedMb = 100;
        private int maxZipEntries = 2000;
        private int maxZipRatio = 100;
    }

    @Getter
    @Setter
    public static class Antivirus {
        private boolean enabled = false;
        private boolean requireVerified = false;
        private String clamavHost = "localhost";
        private int clamavPort = 3310;
        private int timeoutMs = 10000;
    }

    @Getter
    @Setter
    public static class Ocr {
        private boolean enabled = true;
        private boolean autoTriggerOnUpload = true;
        private boolean recoveryEnabled = true;
        private String tesseractExecutable = "C:/Program Files/Tesseract-OCR/tesseract.exe";
        private String tessdataPath = "C:/Program Files/Tesseract-OCR/tessdata";
        private String language = "spa";
        private int dpi = 300;
        private int maxPages = 50;
        private int maxImageDimensionPx = 4500;
        private int maxProcessingSeconds = 120;
        private int minNativeCharsPerPage = 30;
        private int poolCoreSize = 2;
        private int poolMaxSize = 4;
        private int poolQueueCapacity = 100;
        private int analysisTtlMinutes = 30;
        private int analysisMaxCacheEntries = 200;
        private long analysisCleanupIntervalMs = 300000L;
    }

    @Getter
    @Setter
    public static class Security {
        private boolean cookieSecure = false;
        private int maxConcurrentSessions = 3;
        private int loginMaxAttempts = 5;
        private int loginWindowMinutes = 15;
    }
}
