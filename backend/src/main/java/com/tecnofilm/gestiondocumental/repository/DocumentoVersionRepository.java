package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.DocumentoVersion;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DocumentoVersionRepository extends JpaRepository<DocumentoVersion, Long> {

    @EntityGraph(attributePaths = {"subidoPor"})
    List<DocumentoVersion> findAllByDocumentoIdOrderByNumeroVersionDesc(Long documentoId);

    @EntityGraph(attributePaths = {"subidoPor"})
    Optional<DocumentoVersion> findByDocumentoIdAndEsActualTrue(Long documentoId);

    @EntityGraph(attributePaths = {"subidoPor"})
    Optional<DocumentoVersion> findByIdAndDocumentoId(Long id, Long documentoId);

    @Query("SELECT COALESCE(MAX(v.numeroVersion), 0) FROM DocumentoVersion v WHERE v.documento.id = :documentoId")
    int findMaxNumeroVersionByDocumentoId(@Param("documentoId") Long documentoId);

    List<DocumentoVersion> findAllBySha256(String sha256);

    @Query("""
            SELECT v FROM DocumentoVersion v
            JOIN FETCH v.documento d
            JOIN FETCH d.departamento
            WHERE v.sha256 = :sha256
              AND d.eliminadoEn IS NULL
              AND d.estado <> com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento.ELIMINADO
            """)
    List<DocumentoVersion> findActivasBySha256(@Param("sha256") String sha256);
}
