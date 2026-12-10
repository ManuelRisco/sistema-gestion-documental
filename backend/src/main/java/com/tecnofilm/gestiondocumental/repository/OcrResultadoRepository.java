package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.OcrResultado;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OcrResultadoRepository extends JpaRepository<OcrResultado, Long> {

    @EntityGraph(attributePaths = {"revisadoPor", "version", "documento"})
    Optional<OcrResultado> findByVersionId(Long versionId);

    @EntityGraph(attributePaths = {"revisadoPor", "version", "documento"})
    Optional<OcrResultado> findByDocumentoIdAndVersionId(Long documentoId, Long versionId);

    List<OcrResultado> findAllByEstado(EstadoOcr estado);

    @Query("""
            SELECT o
            FROM OcrResultado o
            JOIN o.documento d
            WHERE o.estado IN :estados
              AND d.eliminadoEn IS NULL
              AND d.estado <> com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento.ELIMINADO
            ORDER BY o.creadoEn ASC
            """)
    List<OcrResultado> findActivosByEstadoIn(@Param("estados") List<EstadoOcr> estados);

    long countByEstado(EstadoOcr estado);

    @Modifying
    @Query("""
            UPDATE OcrResultado o
            SET o.estado = com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr.PROCESANDO,
                o.iniciadoEn = :ahora,
                o.intentos = o.intentos + 1,
                o.mensajeError = NULL,
                o.actualizadoEn = :ahora
            WHERE o.id = :ocrId
              AND o.estado IN (com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr.PENDIENTE,
                               com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr.ERROR)
            """)
    int marcarComoProcesandoSiElegible(@Param("ocrId") Long ocrId, @Param("ahora") LocalDateTime ahora);
}
