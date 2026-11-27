package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.dto.auth.AuthUserResponse;
import com.tecnofilm.gestiondocumental.dto.auth.LoginRequest;
import com.tecnofilm.gestiondocumental.dto.usuario.CambiarPasswordRequest;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.TooManyRequestsException;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.CustomUserDetails;
import com.tecnofilm.gestiondocumental.security.LoginRateLimiterService;
import com.tecnofilm.gestiondocumental.security.PasswordPolicyValidator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String GENERIC_AUTH_ERROR = "Credenciales inválidas o cuenta no disponible";

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;
    private final SessionRegistry sessionRegistry;
    private final LoginRateLimiterService rateLimiterService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final PasswordEncoder passwordEncoder;
    private final UsuarioRepository usuarioRepository;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;
    private final AppProperties appProperties;

    @Transactional
    public AuthUserResponse login(
            LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String username = request.username().trim().toLowerCase();
        String clientIp = extractClientIp(httpRequest);

        if (rateLimiterService.isBlocked(clientIp, username)) {
            auditService.registrarEventoSeguridad(
                    null,
                    username,
                    null,
                    AuditAction.LOGIN_BLOQUEADO_RATE_LIMIT,
                    "AUTH",
                    null,
                    Map.of("motivo", "EXCESO_INTENTOS_AUTENTICACION")
            );
            throw new TooManyRequestsException(
                    "Demasiados intentos fallidos de inicio de sesión. Intente nuevamente más tarde.");
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, request.password())
            );
        } catch (AuthenticationException ex) {
            rateLimiterService.recordFailure(clientIp, username);
            Long userId = usuarioRepository.findByUsernameAndEliminadoEnIsNull(username)
                    .map(Usuario::getId)
                    .orElse(null);
            auditService.registrarEventoSeguridad(
                    userId,
                    username,
                    null,
                    AuditAction.LOGIN_FALLIDO,
                    "AUTH",
                    userId,
                    Map.of("motivo", ex.getClass().getSimpleName())
            );
            throw new BadCredentialsException(GENERIC_AUTH_ERROR);
        }

        rateLimiterService.resetForSuccess(clientIp, username);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        // Crea sesión si no existe, aplica session fixation protection y registra sesión concurrente
        httpRequest.getSession(true);
        sessionAuthenticationStrategy.onAuthentication(authentication, httpRequest, httpResponse);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        Usuario usuario = usuarioRepository.findByUsernameAndEliminadoEnIsNull(username)
                .orElseThrow(() -> new BadCredentialsException(GENERIC_AUTH_ERROR));
        usuario.setUltimoAcceso(LocalDateTime.now());
        usuarioRepository.save(usuario);

        auditService.registrarEvento(
                usuario,
                usuario.getUsername(),
                null,
                AuditAction.LOGIN_EXITOSO,
                "USUARIO",
                usuario.getId(),
                Map.of("requiereCambioPassword", Boolean.TRUE.equals(usuario.getRequiereCambioPassword()))
        );

        return toAuthResponse(usuario);
    }

    @Transactional
    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof CustomUserDetails details) {
            Usuario usuario = usuarioRepository.findById(details.getId()).orElse(null);
            auditService.registrarEvento(
                    usuario,
                    details.getUsername(),
                    null,
                    AuditAction.LOGOUT,
                    "USUARIO",
                    details.getId(),
                    Map.of("motivo", "CIERRE_SESION_MANUAL")
            );
        }

        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            String sessionId = session.getId();
            SessionInformation sessionInfo = sessionRegistry.getSessionInformation(sessionId);
            if (sessionInfo != null) {
                sessionInfo.expireNow();
            }
            sessionRegistry.removeSessionInformation(sessionId);
        }

        new SecurityContextLogoutHandler().logout(httpRequest, httpResponse, auth);

        ResponseCookie clearCookie = ResponseCookie.from("JSESSIONID", "")
                .path("/")
                .httpOnly(true)
                .sameSite("Lax")
                .secure(appProperties.getSecurity().isCookieSecure())
                .maxAge(0)
                .build();
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, clearCookie.toString());
    }

    @Transactional(readOnly = true)
    public AuthUserResponse getCurrentUserProfile() {
        return toAuthResponse(currentUserService.getCurrentUser());
    }

    @Transactional
    public void changeOwnPassword(
            CambiarPasswordRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        Usuario usuario = currentUserService.getCurrentUser();

        if (!passwordEncoder.matches(request.passwordActual(), usuario.getPasswordHash())) {
            throw new BusinessRuleException("La contraseña actual es incorrecta");
        }
        if (passwordEncoder.matches(request.passwordNueva(), usuario.getPasswordHash())) {
            throw new BusinessRuleException("La nueva contraseña debe ser diferente a la actual");
        }
        passwordPolicyValidator.validate(request.passwordNueva());

        boolean eraCambioObligatorio = Boolean.TRUE.equals(usuario.getRequiereCambioPassword());
        usuario.setPasswordHash(passwordEncoder.encode(request.passwordNueva()));
        usuario.setRequiereCambioPassword(Boolean.FALSE);
        Usuario guardado = usuarioRepository.save(usuario);

        CustomUserDetails updatedDetails = new CustomUserDetails(guardado);
        UsernamePasswordAuthenticationToken newAuth = new UsernamePasswordAuthenticationToken(
                updatedDetails, null, updatedDetails.getAuthorities());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(newAuth);
        SecurityContextHolder.setContext(context);

        if (httpRequest.getSession(false) != null) {
            httpRequest.changeSessionId();
        }
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        auditService.registrarEvento(
                guardado,
                guardado.getUsername(),
                null,
                AuditAction.CAMBIO_PASSWORD,
                "USUARIO",
                guardado.getId(),
                Map.of(
                        "tipo", eraCambioObligatorio ? "OBLIGATORIO" : "VOLUNTARIO",
                        "cambioObligatorioCompletado", eraCambioObligatorio
                )
        );
    }

    private AuthUserResponse toAuthResponse(Usuario usuario) {
        return new AuthUserResponse(
                usuario.getId(),
                usuario.getUsername(),
                usuario.getEmail(),
                usuario.getNombres(),
                usuario.getApellidos(),
                usuario.getDepartamento().getId(),
                usuario.getDepartamento().getCodigo(),
                usuario.getDepartamento().getNombre(),
                usuario.getRoles().stream()
                        .map(Rol::getNombre)
                        .collect(Collectors.toCollection(TreeSet::new)),
                usuario.getPuedeSubirDocumentos(),
                usuario.getRequiereCambioPassword(),
                usuario.getUltimoAcceso()
        );
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
