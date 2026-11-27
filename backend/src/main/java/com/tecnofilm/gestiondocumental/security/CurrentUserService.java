package com.tecnofilm.gestiondocumental.security;

import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.exception.AccessDeniedBusinessException;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resuelve el usuario autenticado actual desde el contexto de Spring Security.
 * No permite fallback anónimo: toda operación protegida requiere sesión válida.
 */
@Service
@RequiredArgsConstructor
public class CurrentUserService {

    private final UsuarioRepository usuarioRepository;

    @Transactional(readOnly = true)
    public Usuario getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            throw new AccessDeniedBusinessException("Se requiere una sesión autenticada válida");
        }

        String username = auth.getName();
        Usuario usuario = usuarioRepository.findByUsernameAndEliminadoEnIsNull(username)
                .orElseThrow(() -> new AccessDeniedBusinessException("La cuenta autenticada no está disponible"));

        if (!Boolean.TRUE.equals(usuario.getActivo())
                || !Boolean.TRUE.equals(usuario.getDepartamento().getActivo())
                || usuario.getDepartamento().getEliminadoEn() != null) {
            throw new AccessDeniedBusinessException("La cuenta o su departamento se encuentran desactivados");
        }

        return usuario;
    }
}
