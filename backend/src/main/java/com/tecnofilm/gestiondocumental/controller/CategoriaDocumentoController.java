package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaRequest;
import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaResponse;
import com.tecnofilm.gestiondocumental.dto.departamento.EstadoActivoRequest;
import com.tecnofilm.gestiondocumental.service.CategoriaDocumentoService;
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
@RequestMapping("/api/categorias")
@RequiredArgsConstructor
@Tag(name = "Categorías Documentales", description = "Gestión del catálogo de categorías documentales")
public class CategoriaDocumentoController {

    private final CategoriaDocumentoService categoriaService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Listar categorías documentales")
    public ResponseEntity<List<CategoriaResponse>> listar(
            @RequestParam(defaultValue = "false") boolean soloActivas
    ) {
        return ResponseEntity.ok(categoriaService.listar(soloActivas));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Obtener categoría por ID")
    public ResponseEntity<CategoriaResponse> obtenerPorId(@PathVariable Long id) {
        return ResponseEntity.ok(categoriaService.obtenerPorId(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Crear categoría documental")
    public ResponseEntity<CategoriaResponse> crear(@Valid @RequestBody CategoriaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(categoriaService.crear(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Actualizar categoría documental")
    public ResponseEntity<CategoriaResponse> actualizar(
            @PathVariable Long id,
            @Valid @RequestBody CategoriaRequest request
    ) {
        return ResponseEntity.ok(categoriaService.actualizar(id, request));
    }

    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Activar o desactivar categoría documental")
    public ResponseEntity<CategoriaResponse> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody EstadoActivoRequest request
    ) {
        return ResponseEntity.ok(categoriaService.cambiarEstado(id, request.activo()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN_TI')")
    @Operation(summary = "Eliminar categoría lógicamente")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        categoriaService.eliminarLogico(id);
        return ResponseEntity.noContent().build();
    }
}
