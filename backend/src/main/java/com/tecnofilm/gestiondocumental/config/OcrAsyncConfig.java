package com.tecnofilm.gestiondocumental.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Configura un pool acotado de hilos para procesamiento OCR asíncrono
 * sin bloquear las respuestas HTTP ni saturar CPU/RAM.
 */
@Configuration
@EnableAsync
@EnableScheduling
@RequiredArgsConstructor
public class OcrAsyncConfig {

    private final AppProperties appProperties;

    @Bean(name = "ocrTaskExecutor")
    public Executor ocrTaskExecutor() {
        AppProperties.Ocr cfg = appProperties.getOcr();
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(Math.max(1, cfg.getPoolCoreSize()));
        executor.setMaxPoolSize(Math.max(cfg.getPoolCoreSize(), cfg.getPoolMaxSize()));
        executor.setQueueCapacity(Math.max(10, cfg.getPoolQueueCapacity()));
        executor.setThreadNamePrefix("ocr-worker-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
