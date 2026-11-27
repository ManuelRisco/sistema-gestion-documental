package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoRequest;
import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoResponse;
import com.tecnofilm.gestiondocumental.dto.departamento.EstadoActivoRequest;
import com.tecnofilm.gestiondocumental.service.DepartamentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/departamentos")
@RequiredArgsConstructor
@Tag(name = "Departamentos", description = "Gestión de áreas organizacionales de Tecnofilm")
public class DepartamentoController {

    private final DepartamentoService departamentoService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Listar departamentos", description = "Lista departamentos activos o todos los no eliminados")
    public ResponseEntity<List<DepartamentoResponse>> listar(
            @RequestParam(defaultValue = "false") boolean soloActivos
    ) {
        return ResponseEntity.ok(departamentoService.listar(soloActivos));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Obtener departamento por ID")
    public ResponseEntity<DepartamentoResponse> obtenerPorId(@PathVariable Long id) {
        return ResponseEntity.ok(departamentoService.obtenerPorId(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Crear departamento")
    public ResponseEntity<DepartamentoResponse> crear(@Valid @RequestBody DepartamentoRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(departamentoService.crear(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Actualizar departamento")
    public ResponseEntity<DepartamentoResponse> actualizar(
            @PathVariable Long id,
            @Valid @RequestBody DepartamentoRequest request
    ) {
        return ResponseEntity.ok(departamentoService.actualizar(id, request));
    }

    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Activar o desactivar departamento")
    public ResponseEntity<DepartamentoResponse> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody EstadoActivoRequest request
    ) {
        return ResponseEntity.ok(departamentoService.cambiarEstado(id, request.activo()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Eliminar departamento lógicamente")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        departamentoService.eliminarLogico(id);
        return ResponseEntity.noContent().build();
    }
}
