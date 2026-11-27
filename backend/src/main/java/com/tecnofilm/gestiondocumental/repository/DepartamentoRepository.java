package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.Departamento;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DepartamentoRepository extends JpaRepository<Departamento, Long> {

    List<Departamento> findAllByEliminadoEnIsNullOrderByNombreAsc();

    List<Departamento> findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc();

    Optional<Departamento> findByIdAndEliminadoEnIsNull(Long id);

    boolean existsByCodigoIgnoreCase(String codigo);

    boolean existsByCodigoIgnoreCaseAndIdNot(String codigo, Long id);

    boolean existsByNombreIgnoreCase(String nombre);

    boolean existsByNombreIgnoreCaseAndIdNot(String nombre, Long id);
}
