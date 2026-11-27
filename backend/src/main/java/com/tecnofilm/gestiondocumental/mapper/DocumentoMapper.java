package com.tecnofilm.gestiondocumental.mapper;

import com.tecnofilm.gestiondocumental.dto.documento.DocumentoResponse;
import com.tecnofilm.gestiondocumental.dto.documento.EtiquetaResumenResponse;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

@Component
public class DocumentoMapper {

    public DocumentoResponse toResponse(Documento entity) {
        Usuario registrador = entity.getRegistradoPor();
        Usuario modificador = entity.getModificadoPor();

        List<EtiquetaResumenResponse> etiquetas = entity.getEtiquetas().stream()
                .sorted(Comparator.comparing(e -> e.getNombre().toLowerCase()))
                .map(e -> new EtiquetaResumenResponse(e.getId(), e.getNombre(), e.getColorHex()))
                .toList();

        return new DocumentoResponse(
                entity.getId(),
                entity.getCodigo(),
                entity.getNombre(),
                entity.getDescripcion(),
                entity.getCategoria().getId(),
                entity.getCategoria().getCodigo(),
                entity.getCategoria().getNombre(),
                entity.getDepartamento().getId(),
                entity.getDepartamento().getCodigo(),
                entity.getDepartamento().getNombre(),
                entity.getFechaDocumento(),
                entity.getNumeroDocumento(),
                entity.getProveedor(),
                entity.getRucEmisor(),
                entity.getNivelConfidencialidad(),
                entity.getEstado(),
                entity.getOrigenRegistro(),
                entity.getConservarOriginalFisico(),
                entity.getUbicacionFisica(),
                entity.getMetadatosExtra(),
                entity.getVersionActual(),
                registrador.getId(),
                registrador.getUsername(),
                registrador.getNombres() + " " + registrador.getApellidos(),
                modificador != null ? modificador.getId() : null,
                modificador != null ? modificador.getUsername() : null,
                etiquetas,
                entity.getCreadoEn(),
                entity.getActualizadoEn()
        );
    }
}
