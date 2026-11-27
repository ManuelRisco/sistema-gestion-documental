package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.documento.EtiquetaResumenResponse;
import com.tecnofilm.gestiondocumental.service.EtiquetaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/etiquetas")
@RequiredArgsConstructor
@Tag(name = "Etiquetas", description = "Catálogo de etiquetas documentales")
public class EtiquetaController {

    private final EtiquetaService etiquetaService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Listar etiquetas activas disponibles para el registro documental")
    public ResponseEntity<List<EtiquetaResumenResponse>> listarActivas() {
        return ResponseEntity.ok(etiquetaService.listarActivas());
    }
}
