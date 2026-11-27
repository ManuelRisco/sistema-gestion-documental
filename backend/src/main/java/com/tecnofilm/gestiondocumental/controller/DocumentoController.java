package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.dto.documento.ArchivoDescargaPayload;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoCreateRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoFiltroRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoUpdateRequest;
import com.tecnofilm.gestiondocumental.dto.documento.DocumentoVersionResponse;
import com.tecnofilm.gestiondocumental.dto.documento.OcrResultadoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.UsuarioDestinatarioResponse;
import com.tecnofilm.gestiondocumental.dto.ocr.DocumentoBusquedaContenidoResponse;
import com.tecnofilm.gestiondocumental.dto.ocr.DocumentoMetadataSugeridaResponse;
import com.tecnofilm.gestiondocumental.dto.ocr.OcrCorreccionRequest;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.ocr.DocumentoAnalisisService;
import com.tecnofilm.gestiondocumental.ocr.OcrManagementService;
import com.tecnofilm.gestiondocumental.ocr.OcrSearchService;
import com.tecnofilm.gestiondocumental.service.DocumentoPermisoService;
import com.tecnofilm.gestiondocumental.service.DocumentoService;
import com.tecnofilm.gestiondocumental.service.DocumentoVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/documentos")
@RequiredArgsConstructor
@Tag(name = "Documentos", description = "Registro, carga física, versiones, visualización, descarga, OCR y búsqueda documental")
public class DocumentoController {

    private final DocumentoService documentoService;
    private final DocumentoVersionService documentoVersionService;
    private final DocumentoPermisoService documentoPermisoService;
    private final OcrManagementService ocrManagementService;
    private final OcrSearchService ocrSearchService;
    private final DocumentoAnalisisService documentoAnalisisService;

    @GetMapping("/permisos/destinatarios-usuarios")
    @Operation(summary = "Listar usuarios activos elegibles para asignar permisos durante el registro")
    public ResponseEntity<List<UsuarioDestinatarioResponse>> listarDestinatariosUsuariosRegistro() {
        return ResponseEntity.ok(documentoPermisoService.listarDestinatariosUsuariosParaRegistro());
    }

    @GetMapping
    @Operation(summary = "Listar documentos autorizados paginados")
    public ResponseEntity<PageResponse<DocumentoResponse>> listar(
            @PageableDefault(size = 20, sort = "creadoEn", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(documentoService.listar(pageable));
    }

    @GetMapping("/buscar")
    @Operation(summary = "Búsqueda avanzada de documentos autorizados con filtros combinables")
    public ResponseEntity<PageResponse<DocumentoResponse>> buscar(
            @RequestParam(required = false) String nombre,
            @RequestParam(required = false) String codigo,
            @RequestParam(required = false) Long departamentoId,
            @RequestParam(required = false) Long categoriaId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @RequestParam(required = false) String numeroDocumento,
            @RequestParam(required = false) String rucEmisor,
            @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) Long registradoPorId,
            @RequestParam(required = false) EstadoDocumento estado,
            @RequestParam(required = false) NivelConfidencialidad nivelConfidencialidad,
            @PageableDefault(size = 20, sort = "creadoEn", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        DocumentoFiltroRequest filtro = new DocumentoFiltroRequest(
                nombre,
                codigo,
                departamentoId,
                categoriaId,
                fechaDesde,
                fechaHasta,
                numeroDocumento,
                rucEmisor,
                proveedor,
                registradoPorId,
                estado,
                nivelConfidencialidad
        );
        return ResponseEntity.ok(documentoService.buscar(filtro, pageable));
    }

    @GetMapping("/buscar-contenido")
    @Operation(summary = "Búsqueda FULLTEXT por contenido OCR/corregido combinada con metadatos")
    public ResponseEntity<PageResponse<DocumentoBusquedaContenidoResponse>> buscarContenido(
            @RequestParam("q") String query,
            @RequestParam(required = false) Long departamentoId,
            @RequestParam(required = false) Long categoriaId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @RequestParam(required = false) String numeroDocumento,
            @RequestParam(required = false) String rucEmisor,
            @RequestParam(required = false) String proveedor,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(ocrSearchService.buscarPorContenido(
                query, departamentoId, categoriaId, fechaDesde, fechaHasta,
                numeroDocumento, rucEmisor, proveedor, pageable
        ));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener detalle del documento por ID")
    public ResponseEntity<DocumentoResponse> obtenerPorId(@PathVariable Long id) {
        return ResponseEntity.ok(documentoService.obtenerPorId(id));
    }

    @GetMapping("/{id}/versiones")
    @Operation(summary = "Consultar versiones registradas de un documento")
    public ResponseEntity<List<DocumentoVersionResponse>> listarVersiones(@PathVariable Long id) {
        return ResponseEntity.ok(documentoService.listarVersiones(id));
    }

    @PostMapping(value = "/{id}/versiones", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Subir una nueva versión inmutable de archivo para un documento existente")
    public ResponseEntity<DocumentoVersionResponse> crearNuevaVersion(
            @PathVariable Long id,
            @RequestPart("archivo") MultipartFile archivo,
            @RequestParam(required = false) String comentarioVersion,
            @RequestParam(defaultValue = "false") boolean confirmarDuplicado
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(documentoVersionService.crearNuevaVersion(id, archivo, comentarioVersion, confirmarDuplicado));
    }

    @GetMapping("/{id}/archivo")
    @Operation(summary = "Descargar o previsualizar mediante streaming la versión actual del documento")
    public ResponseEntity<Resource> obtenerArchivoActual(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean preview
    ) {
        ArchivoDescargaPayload payload = documentoVersionService.prepararDescargaVersionActual(id, preview);
        return buildStreamingResponse(payload);
    }

    @GetMapping("/{id}/versiones/{versionId}/archivo")
    @Operation(summary = "Descargar o previsualizar mediante streaming una versión específica del documento")
    public ResponseEntity<Resource> obtenerArchivoVersion(
            @PathVariable Long id,
            @PathVariable Long versionId,
            @RequestParam(defaultValue = "false") boolean preview
    ) {
        ArchivoDescargaPayload payload = documentoVersionService.prepararDescargaVersionEspecifica(id, versionId, preview);
        return buildStreamingResponse(payload);
    }

    @GetMapping("/{id}/ocr")
    @Operation(summary = "Consultar resultado OCR de la versión actual del documento")
    public ResponseEntity<OcrResultadoResponse> obtenerOcr(@PathVariable Long id) {
        return ResponseEntity.ok(ocrManagementService.obtenerOcrActual(id));
    }

    @GetMapping("/{id}/versiones/{versionId}/ocr")
    @Operation(summary = "Consultar resultado OCR de una versión específica del documento")
    public ResponseEntity<OcrResultadoResponse> obtenerOcrPorVersion(
            @PathVariable Long id,
            @PathVariable Long versionId
    ) {
        return ResponseEntity.ok(ocrManagementService.obtenerOcrPorVersion(id, versionId));
    }

    @PostMapping("/{id}/versiones/{versionId}/ocr/reprocesar")
    @Operation(summary = "Solicitar reprocesamiento asíncrono OCR de una versión específica")
    public ResponseEntity<OcrResultadoResponse> reprocesarOcr(
            @PathVariable Long id,
            @PathVariable Long versionId
    ) {
        return ResponseEntity.accepted().body(ocrManagementService.solicitarReproceso(id, versionId));
    }

    @PutMapping("/{id}/versiones/{versionId}/ocr/correccion")
    @Operation(summary = "Guardar corrección manual del texto OCR conservando el texto original")
    public ResponseEntity<OcrResultadoResponse> corregirOcr(
            @PathVariable Long id,
            @PathVariable Long versionId,
            @Valid @RequestBody OcrCorreccionRequest request
    ) {
        return ResponseEntity.ok(ocrManagementService.guardarCorreccionManual(id, versionId, request));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Registrar metadatos de un nuevo documento")
    public ResponseEntity<DocumentoResponse> crear(@Valid @RequestBody DocumentoCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(documentoService.crear(request));
    }

    @PostMapping(value = "/analizar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Analizar preliminarmente un PDF o imagen para extraer metadatos sugeridos")
    public ResponseEntity<DocumentoMetadataSugeridaResponse> analizarArchivo(
            @RequestPart("archivo") MultipartFile archivo
    ) {
        return ResponseEntity.ok(documentoAnalisisService.analizar(archivo));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Registrar un nuevo documento con su archivo físico inicial")
    public ResponseEntity<DocumentoResponse> crearConArchivo(
            @RequestPart("metadata") @Valid DocumentoCreateRequest metadata,
            @RequestPart("archivo") MultipartFile archivo,
            @RequestParam(required = false) String comentarioVersion,
            @RequestParam(defaultValue = "false") boolean confirmarDuplicado,
            @RequestParam(required = false) String analysisId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(documentoService.crearConArchivo(metadata, archivo, comentarioVersion, confirmarDuplicado, analysisId));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar metadatos del documento")
    public ResponseEntity<DocumentoResponse> actualizar(
            @PathVariable Long id,
            @Valid @RequestBody DocumentoUpdateRequest request
    ) {
        return ResponseEntity.ok(documentoService.actualizar(id, request));
    }

    @PatchMapping("/{id}/archivar")
    @Operation(summary = "Archivar documento")
    public ResponseEntity<DocumentoResponse> archivar(@PathVariable Long id) {
        return ResponseEntity.ok(documentoService.archivar(id));
    }

    @PatchMapping("/{id}/desarchivar")
    @Operation(summary = "Reactivar documento archivado")
    public ResponseEntity<DocumentoResponse> desarchivar(@PathVariable Long id) {
        return ResponseEntity.ok(documentoService.desarchivar(id));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar documento lógicamente")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        documentoService.eliminarLogico(id);
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Resource> buildStreamingResponse(ArchivoDescargaPayload payload) {
        ContentDisposition disposition = (payload.inline()
                ? ContentDisposition.inline()
                : ContentDisposition.attachment())
                .filename(payload.nombreOriginal(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.tipoMime()))
                .contentLength(payload.tamanoBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                .body(payload.resource());
    }
}
