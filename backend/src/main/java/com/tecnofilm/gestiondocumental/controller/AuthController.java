package com.tecnofilm.gestiondocumental.controller;

import com.tecnofilm.gestiondocumental.dto.auth.AuthUserResponse;
import com.tecnofilm.gestiondocumental.dto.auth.CsrfTokenResponse;
import com.tecnofilm.gestiondocumental.dto.auth.LoginRequest;
import com.tecnofilm.gestiondocumental.dto.usuario.CambiarPasswordRequest;
import com.tecnofilm.gestiondocumental.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Autenticación", description = "Inicio de sesión, cierre de sesión, CSRF, perfil y cambio de contraseña")
public class AuthController {

    private final AuthService authService;

    @GetMapping("/csrf")
    @Operation(summary = "Obtener token CSRF inicial", description = "Emite la cookie XSRF-TOKEN para clientes SPA")
    public ResponseEntity<CsrfTokenResponse> csrf(CsrfToken csrfToken) {
        return ResponseEntity.ok(new CsrfTokenResponse(
                csrfToken.getHeaderName(),
                csrfToken.getParameterName(),
                csrfToken.getToken()
        ));
    }

    @PostMapping("/login")
    @Operation(summary = "Iniciar sesión con sesión HttpOnly")
    public ResponseEntity<AuthUserResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        return ResponseEntity.ok(authService.login(request, httpRequest, httpResponse));
    }

    @PostMapping("/logout")
    @Operation(summary = "Cerrar sesión e invalidar JSESSIONID")
    public ResponseEntity<Void> logout(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        authService.logout(httpRequest, httpResponse);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    @Operation(summary = "Consultar perfil del usuario autenticado")
    public ResponseEntity<AuthUserResponse> me() {
        return ResponseEntity.ok(authService.getCurrentUserProfile());
    }

    @PostMapping("/change-password")
    @Operation(summary = "Cambiar contraseña propia")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody CambiarPasswordRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        authService.changeOwnPassword(request, httpRequest, httpResponse);
        return ResponseEntity.noContent().build();
    }
}
