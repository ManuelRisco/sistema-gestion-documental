package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DocumentoRepository extends JpaRepository<Documento, Long>, JpaSpecificationExecutor<Documento> {

    @EntityGraph(attributePaths = {"categoria", "departamento", "registradoPor", "modificadoPor", "etiquetas"})
    Optional<Documento> findByIdAndEliminadoEnIsNull(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Documento d WHERE d.id = :id AND d.eliminadoEn IS NULL")
    Optional<Documento> findForUpdateByIdAndEliminadoEnIsNull(@Param("id") Long id);

    @EntityGraph(attributePaths = {"categoria", "departamento", "registradoPor", "modificadoPor", "etiquetas"})
    Optional<Documento> findByCodigoAndEliminadoEnIsNull(String codigo);

    long countByDepartamentoIdAndEstadoNot(Long departamentoId, EstadoDocumento estado);

    long countByCategoriaIdAndEstadoNot(Long categoriaId, EstadoDocumento estado);
}
