package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.Auditoria;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Criterios dinámicos combinables para consultar la bitácora inmutable de auditoría.
 */
public final class AuditoriaSpecification {

    private AuditoriaSpecification() {
    }

    public static Specification<Auditoria> conFiltros(
            Long usuarioId,
            String accion,
            LocalDate fechaDesde,
            LocalDate fechaHasta
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (usuarioId != null) {
                predicates.add(cb.equal(root.get("usuario").get("id"), usuarioId));
            }
            if (accion != null && !accion.isBlank()) {
                predicates.add(cb.equal(root.get("accion"), accion));
            }
            if (fechaDesde != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("fechaEvento"), fechaDesde.atStartOfDay()));
            }
            if (fechaHasta != null) {
                predicates.add(cb.lessThan(root.get("fechaEvento"), fechaHasta.plusDays(1).atStartOfDay()));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
