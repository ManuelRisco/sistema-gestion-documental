package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.dto.auditoria.AuditoriaResponse;
import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.AuditoriaSpecification;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Servicio de solo lectura para consultar la bitácora inmutable de auditoría.
 * Nunca actualiza ni elimina registros de la tabla auditoria.
 */
@Service
@RequiredArgsConstructor
public class AuditoriaService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("fechaEvento", "accion", "entidadAfectada", "id");

    private final AuditoriaRepository auditoriaRepository;

    @Transactional(readOnly = true)
    public PageResponse<AuditoriaResponse> listar(
            Long usuarioId,
            String accion,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            Pageable pageable) {
        if (usuarioId != null && usuarioId <= 0) {
            throw new BusinessRuleException("El identificador de usuario debe ser positivo");
        }

        String accionNormalizada = null;
        if (accion != null && !accion.isBlank()) {
            accionNormalizada = accion.trim().toUpperCase(Locale.ROOT);
            try {
                AuditAction.valueOf(accionNormalizada);
            } catch (IllegalArgumentException ex) {
                throw new BusinessRuleException("Acción de auditoría no válida: " + accionNormalizada);
            }
        }

        if (fechaDesde != null && fechaHasta != null && fechaDesde.isAfter(fechaHasta)) {
            throw new BusinessRuleException("La fecha desde no puede ser posterior a la fecha hasta");
        }

        Pageable normalizedPageable = normalizarPageable(pageable);
        Page<Auditoria> page = auditoriaRepository.findAll(
                AuditoriaSpecification.conFiltros(usuarioId, accionNormalizada, fechaDesde, fechaHasta),
                normalizedPageable);

        return PageResponse.from(page.map(this::toResponse));
    }

    private Pageable normalizarPageable(Pageable pageable) {
        int page = pageable != null ? Math.max(pageable.getPageNumber(), 0) : 0;
        int size = pageable != null ? Math.min(Math.max(pageable.getPageSize(), 1), MAX_PAGE_SIZE) : 20;

        Sort incomingSort = pageable != null ? pageable.getSort() : Sort.unsorted();
        Sort normalizedSort;
        if (incomingSort.isUnsorted()) {
            normalizedSort = Sort.by(Sort.Direction.DESC, Auditoria::getFechaEvento, Auditoria::getId);
        } else {
            List<Sort.Order> orders = new ArrayList<>();
            boolean hasId = false;
            Sort.Direction tieDirection = Sort.Direction.DESC;
            for (Sort.Order order : incomingSort) {
                if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                    throw new BusinessRuleException("Campo de ordenamiento no permitido en auditoría");
                }
                orders.add(order);
                tieDirection = order.getDirection();
                if ("id".equals(order.getProperty())) {
                    hasId = true;
                }
            }
            if (!hasId) {
                orders.add(Sort.Order.by(Auditoria::getId).with(tieDirection));
            }
            normalizedSort = Sort.by(orders);
        }

        return PageRequest.of(page, size, normalizedSort);
    }

    private AuditoriaResponse toResponse(Auditoria a) {
        return new AuditoriaResponse(
                a.getId(),
                a.getUsuario() != null ? a.getUsuario().getId() : null,
                a.getUsuario() != null ? a.getUsuario().getUsername() : null,
                a.getUsernameIntento(),
                a.getDocumento() != null ? a.getDocumento().getId() : null,
                a.getDocumento() != null ? a.getDocumento().getCodigo() : null,
                a.getAccion(),
                a.getEntidadAfectada(),
                a.getEntidadId(),
                a.getIpOrigen(),
                a.getUserAgent(),
                a.getDetalles(),
                a.getFechaEvento());
    }
}