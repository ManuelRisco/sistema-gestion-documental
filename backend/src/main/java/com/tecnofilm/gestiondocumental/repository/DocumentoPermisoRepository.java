package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.DocumentoPermiso;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface DocumentoPermisoRepository extends JpaRepository<DocumentoPermiso, Long> {

    @EntityGraph(attributePaths = {"usuario", "departamento", "otorgadoPor"})
    List<DocumentoPermiso> findAllByDocumentoIdAndActivoTrueOrderByCreadoEnDesc(Long documentoId);

    @EntityGraph(attributePaths = {"usuario", "departamento", "otorgadoPor"})
    Optional<DocumentoPermiso> findByIdAndDocumentoId(Long id, Long documentoId);

    Optional<DocumentoPermiso> findByDocumentoIdAndUsuarioId(Long documentoId, Long usuarioId);

    Optional<DocumentoPermiso> findByDocumentoIdAndDepartamentoId(Long documentoId, Long departamentoId);

    @Query("""
            SELECT p FROM DocumentoPermiso p
            WHERE p.documento.id = :documentoId
              AND p.activo = true
              AND (p.expiraEn IS NULL OR p.expiraEn > :ahora)
              AND (p.usuario.id = :usuarioId OR p.departamento.id = :departamentoId)
            """)
    List<DocumentoPermiso> findVigentesParaUsuario(
            @Param("documentoId") Long documentoId,
            @Param("usuarioId") Long usuarioId,
            @Param("departamentoId") Long departamentoId,
            @Param("ahora") LocalDateTime ahora
    );
}
