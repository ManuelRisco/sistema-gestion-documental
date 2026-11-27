package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.Auditoria;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface AuditoriaRepository extends JpaRepository<Auditoria, Long>, JpaSpecificationExecutor<Auditoria> {

    @Override
    @EntityGraph(attributePaths = {"usuario", "documento"})
    Page<Auditoria> findAll(Specification<Auditoria> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"usuario", "documento"})
    Page<Auditoria> findAllByOrderByFechaEventoDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"usuario", "documento"})
    Page<Auditoria> findAllByAccionOrderByFechaEventoDesc(String accion, Pageable pageable);

    List<Auditoria> findTop20ByAccionOrderByFechaEventoDesc(String accion);
}
