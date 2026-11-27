package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoriaDocumentoRepository extends JpaRepository<CategoriaDocumento, Long> {

    List<CategoriaDocumento> findAllByEliminadoEnIsNullOrderByNombreAsc();

    List<CategoriaDocumento> findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc();

    Optional<CategoriaDocumento> findByIdAndEliminadoEnIsNull(Long id);

    boolean existsByCodigoIgnoreCase(String codigo);

    boolean existsByCodigoIgnoreCaseAndIdNot(String codigo, Long id);

    boolean existsByNombreIgnoreCase(String nombre);

    boolean existsByNombreIgnoreCaseAndIdNot(String nombre, Long id);
}
