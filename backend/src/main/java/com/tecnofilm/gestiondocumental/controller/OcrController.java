package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.ocr.OcrStatusResponse;
import com.tecnofilm.gestiondocumental.ocr.OcrHealthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ocr")
@RequiredArgsConstructor
@Tag(name = "OCR", description = "Supervisión del motor OCR y cola de procesamiento")
public class OcrController {

    private final OcrHealthService ocrHealthService;

    @GetMapping("/estado")
    @PreAuthorize("hasAnyRole('ADMIN_TI', 'RESPONSABLE_AREA')")
    @Operation(summary = "Consultar estado de Tesseract, idioma configurado y contadores de cola OCR")
    public ResponseEntity<OcrStatusResponse> estado() {
        return ResponseEntity.ok(ocrHealthService.getStatus());
    }
}
