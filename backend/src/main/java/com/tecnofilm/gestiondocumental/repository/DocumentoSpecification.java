package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.dto.documento.DocumentoFiltroRequest;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

/**
 * Constructor dinámico de criterios de búsqueda documental combinables.
 */
public final class DocumentoSpecification {

    private DocumentoSpecification() {
    }

    public static Specification<Documento> conFiltros(DocumentoFiltroRequest filtro) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Excluir documentos eliminados lógicamente salvo que se solicite explícitamente
            predicates.add(cb.isNull(root.get("eliminadoEn")));
            predicates.add(cb.notEqual(root.get("estado"), EstadoDocumento.ELIMINADO));

            if (filtro == null) {
                return cb.and(predicates.toArray(Predicate[]::new));
            }

            if (hasText(filtro.nombre())) {
                predicates.add(cb.like(cb.lower(root.get("nombre")), "%" + filtro.nombre().trim().toLowerCase() + "%"));
            }
            if (hasText(filtro.codigo())) {
                predicates.add(cb.like(cb.lower(root.get("codigo")), "%" + filtro.codigo().trim().toLowerCase() + "%"));
            }
            if (filtro.departamentoId() != null) {
                predicates.add(cb.equal(root.get("departamento").get("id"), filtro.departamentoId()));
            }
            if (filtro.categoriaId() != null) {
                predicates.add(cb.equal(root.get("categoria").get("id"), filtro.categoriaId()));
            }
            if (filtro.fechaDesde() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("fechaDocumento"), filtro.fechaDesde()));
            }
            if (filtro.fechaHasta() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("fechaDocumento"), filtro.fechaHasta()));
            }
            if (hasText(filtro.numeroDocumento())) {
                predicates.add(cb.like(cb.lower(root.get("numeroDocumento")),
                        "%" + filtro.numeroDocumento().trim().toLowerCase() + "%"));
            }
            if (hasText(filtro.rucEmisor())) {
                predicates.add(cb.like(root.get("rucEmisor"), "%" + filtro.rucEmisor().trim() + "%"));
            }
            if (hasText(filtro.proveedor())) {
                predicates.add(cb.like(cb.lower(root.get("proveedor")),
                        "%" + filtro.proveedor().trim().toLowerCase() + "%"));
            }
            if (filtro.registradoPorId() != null) {
                predicates.add(cb.equal(root.get("registradoPor").get("id"), filtro.registradoPorId()));
            }
            if (filtro.estado() != null && filtro.estado() != EstadoDocumento.ELIMINADO) {
                predicates.add(cb.equal(root.get("estado"), filtro.estado()));
            }
            if (filtro.nivelConfidencialidad() != null) {
                predicates.add(cb.equal(root.get("nivelConfidencialidad"), filtro.nivelConfidencialidad()));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
