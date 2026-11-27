package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.dto.ocr.DocumentoBusquedaContenidoResponse;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Servicio de búsqueda documental de texto completo (FULLTEXT MariaDB) sobre
 * texto_extraido y texto_corregido, combinado con filtros estructurados de metadatos
 * y aplicación estricta de autorización documental en la consulta SQL.
 */
@Service
@RequiredArgsConstructor
public class OcrSearchService {

    private static final int SNIPPET_RADIUS = 90;

    private final EntityManager entityManager;
    private final CurrentUserService currentUserService;

    @Transactional(readOnly = true)
    public PageResponse<DocumentoBusquedaContenidoResponse> buscarPorContenido(
            String queryText,
            Long departamentoId,
            Long categoriaId,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            String numeroDocumento,
            String rucEmisor,
            String proveedor,
            Pageable pageable
    ) {
        String q = queryText != null ? queryText.trim() : "";
        if (q.isEmpty()) {
            throw new BusinessRuleException("Debe ingresar al menos un término de búsqueda en el contenido");
        }

        Usuario actual = currentUserService.getCurrentUser();
        Set<String> roles = actual.getRoles().stream().map(Rol::getNombre).collect(Collectors.toSet());
        int esAdminTi = roles.contains(DocumentoAuthorizationService.ROL_ADMIN_TI) ? 1 : 0;
        int esResponsable = roles.contains(DocumentoAuthorizationService.ROL_RESPONSABLE_AREA) ? 1 : 0;
        LocalDateTime ahora = LocalDateTime.now();

        String likePattern = "%" + q.toLowerCase(Locale.ROOT) + "%";
        String numDocPattern = hasText(numeroDocumento) ? "%" + numeroDocumento.trim().toLowerCase(Locale.ROOT) + "%" : null;
        String rucPattern = hasText(rucEmisor) ? "%" + rucEmisor.trim() + "%" : null;
        String provPattern = hasText(proveedor) ? "%" + proveedor.trim().toLowerCase(Locale.ROOT) + "%" : null;

        String fromAndWhere = """
                FROM documentos d
                JOIN departamentos dep ON dep.id = d.departamento_id
                JOIN categorias_documento cat ON cat.id = d.categoria_id
                JOIN documento_versiones v ON v.documento_id = d.id AND v.es_actual = 1
                JOIN ocr_resultados o ON o.version_id = v.id AND o.documento_id = d.id
                WHERE d.eliminado_en IS NULL
                  AND d.estado <> 'ELIMINADO'
                  AND o.estado = 'COMPLETADO'
                  AND (
                      MATCH(o.texto_extraido) AGAINST(:q IN NATURAL LANGUAGE MODE) > 0
                      OR MATCH(o.texto_corregido) AGAINST(:q IN NATURAL LANGUAGE MODE) > 0
                      OR LOWER(COALESCE(o.texto_corregido, '')) LIKE :likePattern
                      OR LOWER(COALESCE(o.texto_extraido, '')) LIKE :likePattern
                  )
                  AND (:departamentoId IS NULL OR d.departamento_id = :departamentoId)
                  AND (:categoriaId IS NULL OR d.categoria_id = :categoriaId)
                  AND (:fechaDesde IS NULL OR d.fecha_documento >= :fechaDesde)
                  AND (:fechaHasta IS NULL OR d.fecha_documento <= :fechaHasta)
                  AND (:numDocPattern IS NULL OR LOWER(COALESCE(d.numero_documento, '')) LIKE :numDocPattern)
                  AND (:rucPattern IS NULL OR COALESCE(d.ruc_emisor, '') LIKE :rucPattern)
                  AND (:provPattern IS NULL OR LOWER(COALESCE(d.proveedor, '')) LIKE :provPattern)
                  AND (
                      d.nivel_confidencialidad = 'PUBLICO_INTERNO'
                      OR (
                          d.nivel_confidencialidad = 'DEPARTAMENTAL'
                          AND (:esAdminTi = 1 OR d.departamento_id = :userDeptoId OR EXISTS (
                              SELECT 1 FROM documento_permisos p
                              WHERE p.documento_id = d.id AND p.activo = 1 AND p.puede_ver = 1
                                AND (p.expira_en IS NULL OR p.expira_en > :ahora)
                                AND (p.usuario_id = :usuarioId OR p.departamento_id = :userDeptoId)
                          ))
                      )
                      OR (
                          d.nivel_confidencialidad = 'CONFIDENCIAL'
                          AND ((:esResponsable = 1 AND d.departamento_id = :userDeptoId) OR EXISTS (
                              SELECT 1 FROM documento_permisos p
                              WHERE p.documento_id = d.id AND p.activo = 1 AND p.puede_ver = 1
                                AND (p.expira_en IS NULL OR p.expira_en > :ahora)
                                AND (p.usuario_id = :usuarioId OR p.departamento_id = :userDeptoId)
                          ))
                      )
                      OR (
                          d.nivel_confidencialidad = 'RESTRINGIDO'
                          AND EXISTS (
                              SELECT 1 FROM documento_permisos p
                              WHERE p.documento_id = d.id AND p.activo = 1 AND p.puede_ver = 1
                                AND (p.expira_en IS NULL OR p.expira_en > :ahora)
                                AND (p.usuario_id = :usuarioId OR p.departamento_id = :userDeptoId)
                          )
                      )
                  )
                """;

        String selectSql = """
                SELECT
                    d.id,
                    d.codigo,
                    d.nombre,
                    d.departamento_id,
                    dep.nombre AS departamento_nombre,
                    d.categoria_id,
                    cat.nombre AS categoria_nombre,
                    d.fecha_documento,
                    d.numero_documento,
                    d.ruc_emisor,
                    d.proveedor,
                    d.nivel_confidencialidad,
                    d.estado,
                    v.id AS version_id,
                    v.numero_version,
                    o.estado AS estado_ocr,
                    GREATEST(
                        MATCH(o.texto_extraido) AGAINST(:q IN NATURAL LANGUAGE MODE),
                        MATCH(o.texto_corregido) AGAINST(:q IN NATURAL LANGUAGE MODE)
                    ) AS relevancia,
                    o.texto_corregido,
                    o.texto_extraido
                """ + fromAndWhere + " ORDER BY relevancia DESC, d.creado_en DESC LIMIT :limit OFFSET :offset";

        String countSql = "SELECT COUNT(*) " + fromAndWhere;

        Query countQuery = entityManager.createNativeQuery(countSql);
        bindCommonParams(countQuery, q, likePattern, departamentoId, categoriaId,
                fechaDesde, fechaHasta, numDocPattern, rucPattern, provPattern,
                esAdminTi, esResponsable, actual.getId(), actual.getDepartamento().getId(), ahora);
        long total = ((Number) countQuery.getSingleResult()).longValue();

        Query selectQuery = entityManager.createNativeQuery(selectSql);
        bindCommonParams(selectQuery, q, likePattern, departamentoId, categoriaId,
                fechaDesde, fechaHasta, numDocPattern, rucPattern, provPattern,
                esAdminTi, esResponsable, actual.getId(), actual.getDepartamento().getId(), ahora);
        selectQuery.setParameter("limit", pageable.getPageSize());
        selectQuery.setParameter("offset", (int) pageable.getOffset());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = selectQuery.getResultList();

        List<DocumentoBusquedaContenidoResponse> items = rows.stream()
                .map(row -> mapRow(row, q))
                .toList();

        return PageResponse.from(new PageImpl<>(items, pageable, total));
    }

    private void bindCommonParams(
            Query query,
            String q,
            String likePattern,
            Long departamentoId,
            Long categoriaId,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            String numDocPattern,
            String rucPattern,
            String provPattern,
            int esAdminTi,
            int esResponsable,
            Long usuarioId,
            Long userDeptoId,
            LocalDateTime ahora
    ) {
        query.setParameter("q", q);
        query.setParameter("likePattern", likePattern);
        query.setParameter("departamentoId", departamentoId);
        query.setParameter("categoriaId", categoriaId);
        query.setParameter("fechaDesde", fechaDesde);
        query.setParameter("fechaHasta", fechaHasta);
        query.setParameter("numDocPattern", numDocPattern);
        query.setParameter("rucPattern", rucPattern);
        query.setParameter("provPattern", provPattern);
        query.setParameter("esAdminTi", esAdminTi);
        query.setParameter("esResponsable", esResponsable);
        query.setParameter("usuarioId", usuarioId);
        query.setParameter("userDeptoId", userDeptoId);
        query.setParameter("ahora", ahora);
    }

    private DocumentoBusquedaContenidoResponse mapRow(Object[] row, String queryText) {
        String textoCorregido = (String) row[17];
        String textoExtraido = (String) row[18];

        String lowerQuery = queryText.toLowerCase(Locale.ROOT);
        boolean enCorregido = textoCorregido != null && containsAnyTerm(textoCorregido.toLowerCase(Locale.ROOT), lowerQuery);
        String origen = enCorregido ? "TEXTO_CORREGIDO" : "TEXTO_OCR";
        String fuente = enCorregido ? textoCorregido : (textoExtraido != null ? textoExtraido : textoCorregido);

        LocalDate fechaDoc = switch (row[7]) {
            case LocalDate ld -> ld;
            case Date sqlDate -> sqlDate.toLocalDate();
            default -> LocalDate.parse(row[7].toString());
        };

        return new DocumentoBusquedaContenidoResponse(
                ((Number) row[0]).longValue(),
                (String) row[1],
                (String) row[2],
                ((Number) row[3]).longValue(),
                (String) row[4],
                ((Number) row[5]).longValue(),
                (String) row[6],
                fechaDoc,
                (String) row[8],
                (String) row[9],
                (String) row[10],
                NivelConfidencialidad.valueOf((String) row[11]),
                EstadoDocumento.valueOf((String) row[12]),
                ((Number) row[13]).longValue(),
                ((Number) row[14]).intValue(),
                EstadoOcr.valueOf((String) row[15]),
                row[16] != null ? ((Number) row[16]).doubleValue() : 0.0,
                origen,
                buildSnippet(fuente, queryText)
        );
    }

    private boolean containsAnyTerm(String haystackLower, String queryLower) {
        if (haystackLower.contains(queryLower)) {
            return true;
        }
        for (String term : queryLower.split("\\s+")) {
            if (!term.isBlank() && haystackLower.contains(term)) {
                return true;
            }
        }
        return false;
    }

    private String buildSnippet(String text, String queryText) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        String lowerText = normalized.toLowerCase(Locale.ROOT);
        String lowerQuery = queryText.toLowerCase(Locale.ROOT);

        int idx = lowerText.indexOf(lowerQuery);
        if (idx < 0) {
            for (String term : lowerQuery.split("\\s+")) {
                if (!term.isBlank()) {
                    idx = lowerText.indexOf(term);
                    if (idx >= 0) {
                        break;
                    }
                }
            }
        }
        if (idx < 0) {
            idx = 0;
        }

        int start = Math.max(0, idx - SNIPPET_RADIUS);
        int end = Math.min(normalized.length(), idx + SNIPPET_RADIUS);
        String prefix = start > 0 ? "..." : "";
        String suffix = end < normalized.length() ? "..." : "";
        return prefix + normalized.substring(start, end) + suffix;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
