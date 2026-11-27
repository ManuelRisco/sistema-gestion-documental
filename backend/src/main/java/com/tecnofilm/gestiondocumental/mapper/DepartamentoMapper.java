package com.tecnofilm.gestiondocumental.mapper;

import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoResponse;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import org.springframework.stereotype.Component;

@Component
public class DepartamentoMapper {

    public DepartamentoResponse toResponse(Departamento entity) {
        return new DepartamentoResponse(
                entity.getId(),
                entity.getCodigo(),
                entity.getNombre(),
                entity.getDescripcion(),
                entity.getActivo(),
                entity.getCreadoEn(),
                entity.getActualizadoEn()
        );
    }
}
