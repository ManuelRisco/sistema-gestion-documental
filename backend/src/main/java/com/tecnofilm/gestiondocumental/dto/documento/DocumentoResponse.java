package com.tecnofilm.gestiondocumental.dto.documento;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.entity.enums.OrigenRegistro;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record DocumentoResponse(
        Long id,
        String codigo,
        String nombre,
        String descripcion,
        Long categoriaId,
        String categoriaCodigo,
        String categoriaNombre,
        Long departamentoId,
        String departamentoCodigo,
        String departamentoNombre,
        LocalDate fechaDocumento,
        String numeroDocumento,
        String proveedor,
        String rucEmisor,
        NivelConfidencialidad nivelConfidencialidad,
        EstadoDocumento estado,
        OrigenRegistro origenRegistro,
        Boolean conservarOriginalFisico,
        String ubicacionFisica,
        String metadatosExtra,
        Integer versionActual,
        Long registradoPorId,
        String registradoPorUsername,
        String registradoPorNombreCompleto,
        Long modificadoPorId,
        String modificadoPorUsername,
        List<EtiquetaResumenResponse> etiquetas,
        LocalDateTime creadoEn,
        LocalDateTime actualizadoEn
) {
}
