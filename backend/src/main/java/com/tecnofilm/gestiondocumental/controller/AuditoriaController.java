package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.auditoria.AuditoriaResponse;
import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.service.AuditoriaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/auditoria")
@PreAuthorize("hasRole('ADMIN_TI')")
@RequiredArgsConstructor
@Tag(name = "Auditoría", description = "Consulta de bitácora inmutable de seguridad y operaciones (solo ADMIN_TI)")
public class AuditoriaController {

    private final AuditoriaService auditoriaService;

    @GetMapping
    @Operation(summary = "Consultar registros de auditoría paginados con filtros opcionales")
    public ResponseEntity<PageResponse<AuditoriaResponse>> listar(
            @RequestParam(required = false) Long usuarioId,
            @RequestParam(required = false) String accion,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @PageableDefault(size = 20, sort = "fechaEvento", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(auditoriaService.listar(usuarioId, accion, fechaDesde, fechaHasta, pageable));
    }
}
