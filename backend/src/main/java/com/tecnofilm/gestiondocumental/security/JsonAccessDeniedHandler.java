package com.tecnofilm.gestiondocumental.security;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Responde en formato JSON estándar (HTTP 403) y audita intentos de acceso denegado o fallos CSRF.
 */
@Component
@RequiredArgsConstructor
public class JsonAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        boolean isCsrf = accessDeniedException instanceof CsrfException;
        String message = isCsrf
                ? "Token CSRF inválido o ausente"
                : "No tiene permisos para acceder a este recurso";

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Long usuarioId = null;
        String username = null;
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            usuarioId = details.getId();
            username = details.getUsername();
        }

        auditService.registrarEventoSeguridad(
                usuarioId,
                username,
                null,
                AuditAction.ACCESO_DENEGADO,
                isCsrf ? "CSRF" : "ENDPOINT",
                null,
                Map.of(
                        "metodo", request.getMethod(),
                        "ruta", request.getRequestURI(),
                        "motivo", isCsrf ? "CSRF_INVALIDO_O_AUSENTE" : "PERMISO_INSUFICIENTE"
                )
        );

        ApiError error = new ApiError(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                message,
                request.getRequestURI()
        );
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }
}
