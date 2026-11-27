package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.documento.DocumentoPermisoRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoPermisoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.UsuarioDestinatarioResponse;
import com.tecnofilm.gestiondocumental.service.DocumentoPermisoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/documentos/{documentoId}/permisos")
@RequiredArgsConstructor
@Tag(name = "Permisos Documentales", description = "Asignación y revocación de permisos explícitos sobre documentos")
public class DocumentoPermisoController {

    private final DocumentoPermisoService permisoService;

    @GetMapping
    @Operation(summary = "Listar permisos vigentes de un documento")
    public ResponseEntity<List<DocumentoPermisoResponse>> listar(@PathVariable Long documentoId) {
        return ResponseEntity.ok(permisoService.listarPorDocumento(documentoId));
    }

    @GetMapping("/destinatarios-usuarios")
    @Operation(summary = "Listar usuarios activos elegibles para asignar permisos en un documento")
    public ResponseEntity<List<UsuarioDestinatarioResponse>> listarDestinatariosUsuarios(
            @PathVariable Long documentoId
    ) {
        return ResponseEntity.ok(permisoService.listarDestinatariosUsuarios(documentoId));
    }

    @PostMapping
    @Operation(summary = "Otorgar o actualizar permiso explícito a un usuario o departamento")
    public ResponseEntity<DocumentoPermisoResponse> otorgar(
            @PathVariable Long documentoId,
            @Valid @RequestBody DocumentoPermisoRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(permisoService.otorgar(documentoId, request));
    }

    @PutMapping("/{permisoId}")
    @Operation(summary = "Actualizar un permiso explícito existente")
    public ResponseEntity<DocumentoPermisoResponse> actualizar(
            @PathVariable Long documentoId,
            @PathVariable Long permisoId,
            @Valid @RequestBody DocumentoPermisoRequest request
    ) {
        return ResponseEntity.ok(permisoService.actualizar(documentoId, permisoId, request));
    }

    @DeleteMapping("/{permisoId}")
    @Operation(summary = "Revocar permiso explícito")
    public ResponseEntity<Void> revocar(
            @PathVariable Long documentoId,
            @PathVariable Long permisoId
    ) {
        permisoService.revocar(documentoId, permisoId);
        return ResponseEntity.noContent().build();
    }
}
