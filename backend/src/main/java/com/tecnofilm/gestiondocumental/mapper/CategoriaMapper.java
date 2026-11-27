package com.tecnofilm.gestiondocumental.mapper;

import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaResponse;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import org.springframework.stereotype.Component;

@Component
public class CategoriaMapper {

    public CategoriaResponse toResponse(CategoriaDocumento entity) {
        return new CategoriaResponse(
                entity.getId(),
                entity.getCodigo(),
                entity.getNombre(),
                entity.getDescripcion(),
                entity.getRequiereOcrPorDefecto(),
                entity.getActivo(),
                entity.getCreadoEn(),
                entity.getActualizadoEn()
        );
    }
}
