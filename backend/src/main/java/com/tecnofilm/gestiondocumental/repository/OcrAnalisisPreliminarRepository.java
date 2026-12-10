package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.OcrAnalisisPreliminar;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface OcrAnalisisPreliminarRepository extends JpaRepository<OcrAnalisisPreliminar, Long> {

    @EntityGraph(attributePaths = {"usuario", "documento"})
    Optional<OcrAnalisisPreliminar> findByAnalysisId(String analysisId);

    Optional<OcrAnalisisPreliminar> findByAnalysisIdAndUsuarioIdAndConsumidoFalse(String analysisId, Long usuarioId);

    Optional<OcrAnalisisPreliminar> findFirstByUsuarioIdAndSha256OrderByCreadoEnDesc(Long usuarioId, String sha256);

    Optional<OcrAnalisisPreliminar> findFirstByUsuarioIdAndSha256AndConsumidoFalseOrderByCreadoEnDesc(
            Long usuarioId,
            String sha256
    );

    @Modifying
    @Query("""
            DELETE FROM OcrAnalisisPreliminar a
            WHERE a.consumido = false
              AND a.creadoEn < :cutoff
            """)
    int deleteUnconsumedOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
