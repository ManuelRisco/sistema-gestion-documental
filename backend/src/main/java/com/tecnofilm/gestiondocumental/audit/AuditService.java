package com.tecnofilm.gestiondocumental.audit;

import com.tecnofilm.gestiondocumental.entity.Auditoria;
import com.tecnofilm.gestiondocumental.entity.Documento;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.repository.AuditoriaRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Servicio centralizado e inmutable de auditoría de seguridad y operaciones documentales.
 * Solo inserta registros en la tabla auditoria, respetando los triggers de inmutabilidad.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final List<String> CLAVES_SENSIBLES = List.of(
            "password", "clave", "token", "csrf", "xsrf", "jsessionid", "session", "textoextraido", "contenido"
    );

    private final AuditoriaRepository auditoriaRepository;
    private final UsuarioRepository usuarioRepository;
    private final DocumentoRepository documentoRepository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.REQUIRED)
    public void registrarEvento(
            Usuario usuario,
            String usernameIntento,
            Documento documento,
            AuditAction accion,
            String entidadAfectada,
            Long entidadId,
            Map<String, Object> detalles
    ) {
        persistir(usuario, usernameIntento, documento, accion, entidadAfectada, entidadId, detalles);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarEventoSeguridad(
            Long usuarioId,
            String usernameIntento,
            Long documentoId,
            AuditAction accion,
            String entidadAfectada,
            Long entidadId,
            Map<String, Object> detalles
    ) {
        Usuario usuario = usuarioId != null ? usuarioRepository.findById(usuarioId).orElse(null) : null;
        Documento documento = documentoId != null ? documentoRepository.findById(documentoId).orElse(null) : null;
        persistir(usuario, usernameIntento, documento, accion, entidadAfectada, entidadId, detalles);
    }

    private void persistir(
            Usuario usuario,
            String usernameIntento,
            Documento documento,
            AuditAction accion,
            String entidadAfectada,
            Long entidadId,
            Map<String, Object> detalles
    ) {
        HttpServletRequest request = currentHttpRequest();
        String ipOrigen = extractIp(request);
        String userAgent = extractUserAgent(request);
        String usernameFinal = usernameIntento != null
                ? truncar(usernameIntento, 60)
                : (usuario != null ? usuario.getUsername() : null);

        Auditoria registro = Auditoria.builder()
                .usuario(usuario)
                .usernameIntento(usernameFinal)
                .documento(documento)
                .accion(accion.name())
                .entidadAfectada(truncar(entidadAfectada, 60))
                .entidadId(entidadId)
                .ipOrigen(ipOrigen)
                .userAgent(userAgent)
                .detalles(serializarDetalles(detalles))
                .build();

        auditoriaRepository.save(registro);
    }

    private String serializarDetalles(Map<String, Object> detalles) {
        if (detalles == null || detalles.isEmpty()) {
            return null;
        }
        Map<String, Object> limpios = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : detalles.entrySet()) {
            String key = entry.getKey();
            if (key == null) {
                continue;
            }
            String lower = key.toLowerCase(Locale.ROOT);
            boolean esSensible = CLAVES_SENSIBLES.stream().anyMatch(lower::contains);
            if (!esSensible && entry.getValue() != null) {
                limpios.put(key, entry.getValue());
            }
        }
        if (limpios.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(limpios);
        } catch (JacksonException ex) {
            log.warn("No se pudo serializar el mapa de detalles de auditoría: {}", ex.getMessage());
            return null;
        }
    }

    private HttpServletRequest currentHttpRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }

    private String extractIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        String raw = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
        return truncar(raw, 45);
    }

    private String extractUserAgent(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        return truncar(request.getHeader("User-Agent"), 255);
    }

    private String truncar(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }
}
