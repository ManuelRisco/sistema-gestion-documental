package com.tecnofilm.gestiondocumental.security;

import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Representación de seguridad del usuario autenticado dentro de la sesión HTTP.
 * equals/hashCode basados en username son necesarios para SessionRegistry.
 */
@Getter
public class CustomUserDetails implements UserDetails {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String username;
    private final String email;
    private final String nombres;
    private final String apellidos;
    private final String password;
    private final Long departamentoId;
    private final String departamentoCodigo;
    private final String departamentoNombre;
    private final boolean puedeSubirDocumentos;
    private final boolean enabled;
    private final boolean requiereCambioPassword;
    private final Set<String> roles;
    private final Collection<? extends GrantedAuthority> authorities;

    public CustomUserDetails(Usuario usuario) {
        this.id = usuario.getId();
        this.username = usuario.getUsername();
        this.email = usuario.getEmail();
        this.nombres = usuario.getNombres();
        this.apellidos = usuario.getApellidos();
        this.password = usuario.getPasswordHash();
        this.departamentoId = usuario.getDepartamento().getId();
        this.departamentoCodigo = usuario.getDepartamento().getCodigo();
        this.departamentoNombre = usuario.getDepartamento().getNombre();
        this.puedeSubirDocumentos = Boolean.TRUE.equals(usuario.getPuedeSubirDocumentos());
        this.enabled = Boolean.TRUE.equals(usuario.getActivo())
                && usuario.getEliminadoEn() == null
                && Boolean.TRUE.equals(usuario.getDepartamento().getActivo())
                && usuario.getDepartamento().getEliminadoEn() == null;
        this.requiereCambioPassword = Boolean.TRUE.equals(usuario.getRequiereCambioPassword());
        this.roles = usuario.getRoles().stream()
                .map(Rol::getNombre)
                .collect(Collectors.toCollection(TreeSet::new));
        this.authorities = this.roles.stream()
                .map(rol -> new SimpleGrantedAuthority("ROLE_" + rol))
                .toList();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    public boolean hasRole(String roleName) {
        return roles.contains(roleName);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CustomUserDetails that)) {
            return false;
        }
        return Objects.equals(username, that.username);
    }

    @Override
    public int hashCode() {
        return Objects.hash(username);
    }
}
