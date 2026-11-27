package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.Etiqueta;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EtiquetaRepository extends JpaRepository<Etiqueta, Long> {

    List<Etiqueta> findAllByActivoTrueOrderByNombreAsc();
}
