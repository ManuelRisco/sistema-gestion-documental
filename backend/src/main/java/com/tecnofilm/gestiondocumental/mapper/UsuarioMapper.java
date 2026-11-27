package com.tecnofilm.gestiondocumental.mapper;

import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioResponse;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Component
public class UsuarioMapper {

    public UsuarioResponse toResponse(Usuario entity) {
        Set<String> roleNames = entity.getRoles().stream()
                .map(Rol::getNombre)
                .collect(Collectors.toCollection(TreeSet::new));

        return new UsuarioResponse(
                entity.getId(),
                entity.getUsername(),
                entity.getEmail(),
                entity.getNombres(),
                entity.getApellidos(),
                entity.getDepartamento().getId(),
                entity.getDepartamento().getCodigo(),
                entity.getDepartamento().getNombre(),
                roleNames,
                entity.getPuedeSubirDocumentos(),
                entity.getActivo(),
                entity.getRequiereCambioPassword(),
                entity.getUltimoAcceso(),
                entity.getCreadoEn(),
                entity.getActualizadoEn()
        );
    }
}
