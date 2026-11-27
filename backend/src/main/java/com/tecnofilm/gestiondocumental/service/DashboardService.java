package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardAgrupacionItem;
import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardDocumentoReciente;
import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardOcrResumen;
import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardOcrTecnico;
import com.tecnofilm.gestiondocumental.dto.dashboard.DashboardResumenResponse;
import com.tecnofilm.gestiondocumental.dto.ocr.OcrStatusResponse;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.ocr.OcrHealthService;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoSpecification;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.DocumentoAuthorizationService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Servicio de agregación y resumen documental del Dashboard.
 * Ejecuta consultas SQL de agregación en MariaDB respetando estrictamente
 * las reglas de autorización y confidencialidad vigentes.
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int MAX_DOCUMENTOS_RECIENTES = 8;

    private static final String VISIBLE_DOCUMENT_PREDICATE_SQL = """
            d.eliminado_en IS NULL
            AND d.estado <> 'ELIMINADO'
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

    private final EntityManager entityManager;
    private final DocumentoRepository documentoRepository;
    private final CurrentUserService currentUserService;
    private final DocumentoAuthorizationService authorizationService;
    private final OcrHealthService ocrHealthService;

    @Transactional(readOnly = true)
    public DashboardResumenResponse obtenerResumen() {
        Usuario actual = currentUserService.getCurrentUser();
        Set<String> roles = actual.getRoles().stream()
                .map(Rol::getNombre)
                .collect(Collectors.toSet());

        boolean esAdminTi = roles.contains(DocumentoAuthorizationService.ROL_ADMIN_TI);
        boolean esResponsable = roles.contains(DocumentoAuthorizationService.ROL_RESPONSABLE_AREA);
        AuthFilterParams authParams = new AuthFilterParams(
                esAdminTi ? 1 : 0,
                esResponsable ? 1 : 0,
                actual.getId(),
                actual.getDepartamento().getId(),
                LocalDateTime.now()
        );

        Specification<Documento> visibleSpec = DocumentoSpecification.conFiltros(null)
                .and(authorizationService.especificacionVisiblePara(actual));

        long totalDocumentos = documentoRepository.count(visibleSpec);
        long almacenamientoBytes = consultarAlmacenamientoVisible(authParams);
        List<DashboardAgrupacionItem> porDepartamento = consultarAgrupacion(
                """
                SELECT dep.id, dep.codigo, dep.nombre, COUNT(d.id) AS total
                FROM documentos d
                JOIN departamentos dep ON dep.id = d.departamento_id
                WHERE
                """ + "\n" + VISIBLE_DOCUMENT_PREDICATE_SQL + "\n" + """
                GROUP BY dep.id, dep.codigo, dep.nombre
                ORDER BY total DESC, dep.nombre ASC
                """,
                authParams
        );
        List<DashboardAgrupacionItem> porCategoria = consultarAgrupacion(
                """
                SELECT cat.id, cat.codigo, cat.nombre, COUNT(d.id) AS total
                FROM documentos d
                JOIN categorias_documento cat ON cat.id = d.categoria_id
                WHERE
                """ + "\n" + VISIBLE_DOCUMENT_PREDICATE_SQL + "\n" + """
                GROUP BY cat.id, cat.codigo, cat.nombre
                ORDER BY total DESC, cat.nombre ASC
                """,
                authParams
        );
        DashboardOcrResumen ocrResumen = consultarResumenOcrVisible(authParams);
        DashboardOcrTecnico ocrTecnico = esAdminTi ? construirEstadoTecnicoOcr() : null;
        List<DashboardDocumentoReciente> recientes = consultarDocumentosRecientes(visibleSpec);

        return new DashboardResumenResponse(
                totalDocumentos,
                almacenamientoBytes,
                porDepartamento,
                porCategoria,
                ocrResumen,
                ocrTecnico,
                recientes
        );
    }

    private long consultarAlmacenamientoVisible(AuthFilterParams authParams) {
        String sql = """
                SELECT COALESCE(SUM(v.tamano_bytes), 0)
                FROM documento_versiones v
                JOIN documentos d ON d.id = v.documento_id
                WHERE
                """ + "\n" + VISIBLE_DOCUMENT_PREDICATE_SQL;

        Query query = entityManager.createNativeQuery(sql);
        bindAuthParams(query, authParams);
        Object result = query.getSingleResult();
        return result != null ? ((Number) result).longValue() : 0L;
    }

    private List<DashboardAgrupacionItem> consultarAgrupacion(String sql, AuthFilterParams authParams) {
        Query query = entityManager.createNativeQuery(sql);
        bindAuthParams(query, authParams);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream()
                .map(row -> new DashboardAgrupacionItem(
                        ((Number) row[0]).longValue(),
                        (String) row[1],
                        (String) row[2],
                        ((Number) row[3]).longValue()
                ))
                .toList();
    }

    private DashboardOcrResumen consultarResumenOcrVisible(AuthFilterParams authParams) {
        String sql = """
                SELECT o.estado, COUNT(o.id)
                FROM ocr_resultados o
                JOIN documento_versiones v ON v.id = o.version_id AND v.es_actual = 1
                JOIN documentos d ON d.id = o.documento_id
                WHERE
                """ + "\n" + VISIBLE_DOCUMENT_PREDICATE_SQL + "\n" + """
                GROUP BY o.estado
                """;

        Query query = entityManager.createNativeQuery(sql);
        bindAuthParams(query, authParams);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        Map<EstadoOcr, Long> counts = new EnumMap<>(EstadoOcr.class);
        for (Object[] row : rows) {
            if (row[0] != null && row[1] != null) {
                counts.put(EstadoOcr.valueOf(row[0].toString()), ((Number) row[1]).longValue());
            }
        }

        return new DashboardOcrResumen(
                counts.getOrDefault(EstadoOcr.PENDIENTE, 0L),
                counts.getOrDefault(EstadoOcr.PROCESANDO, 0L),
                counts.getOrDefault(EstadoOcr.COMPLETADO, 0L),
                counts.getOrDefault(EstadoOcr.ERROR, 0L)
        );
    }

    private List<DashboardDocumentoReciente> consultarDocumentosRecientes(Specification<Documento> visibleSpec) {
        PageRequest pageable = PageRequest.of(
                0,
                MAX_DOCUMENTOS_RECIENTES,
                Sort.by(Sort.Direction.DESC, Documento::getCreadoEn, Documento::getId)
        );
        return documentoRepository.findAll(visibleSpec, pageable).getContent().stream()
                .map(doc -> new DashboardDocumentoReciente(
                        doc.getId(),
                        doc.getCodigo(),
                        doc.getNombre(),
                        doc.getDepartamento().getNombre(),
                        doc.getFechaDocumento(),
                        doc.getEstado(),
                        doc.getNivelConfidencialidad()
                ))
                .toList();
    }

    private DashboardOcrTecnico construirEstadoTecnicoOcr() {
        OcrStatusResponse status = ocrHealthService.getStatus();
        return new DashboardOcrTecnico(
                status.enabled(),
                status.tesseractDisponible(),
                status.idiomaDisponible(),
                status.idiomaConfigurado(),
                status.erroresConfiguracion()
        );
    }

    private void bindAuthParams(Query query, AuthFilterParams params) {
        query.setParameter("esAdminTi", params.esAdminTi());
        query.setParameter("esResponsable", params.esResponsable());
        query.setParameter("usuarioId", params.usuarioId());
        query.setParameter("userDeptoId", params.userDeptoId());
        query.setParameter("ahora", params.ahora());
    }

    private record AuthFilterParams(
            int esAdminTi,
            int esResponsable,
            Long usuarioId,
            Long userDeptoId,
            LocalDateTime ahora
    ) {
    }
}
