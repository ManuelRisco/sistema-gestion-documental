package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.audit.AuditAction;
import com.tecnofilm.gestiondocumental.audit.AuditService;
import com.tecnofilm.gestiondocumental.dto.common.PageResponse;
import com.tecnofilm.gestiondocumental.dto.usuario.CambiarPasswordRequest;
import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioCreateRequest;
import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioResponse;
import com.tecnofilm.gestiondocumental.dto.usuario.UsuarioUpdateRequest;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.Rol;
import com.tecnofilm.gestiondocumental.entity.Usuario;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.DuplicateResourceException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.mapper.UsuarioMapper;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.RolRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import com.tecnofilm.gestiondocumental.security.CurrentUserService;
import com.tecnofilm.gestiondocumental.security.PasswordPolicyValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final DepartamentoRepository departamentoRepository;
    private final RolRepository rolRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final UsuarioMapper usuarioMapper;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<UsuarioResponse> listar(Long departamentoId, Pageable pageable) {
        Page<Usuario> page = (departamentoId != null)
                ? usuarioRepository.findAllByDepartamentoIdAndEliminadoEnIsNull(departamentoId, pageable)
                : usuarioRepository.findAllByEliminadoEnIsNull(pageable);
        return PageResponse.from(page.map(usuarioMapper::toResponse));
    }

    @Transactional(readOnly = true)
    public UsuarioResponse obtenerPorId(Long id) {
        return usuarioMapper.toResponse(buscarNoEliminado(id));
    }

    @Transactional
    public UsuarioResponse crear(UsuarioCreateRequest request) {
        String username = request.username().trim().toLowerCase();
        String email = request.email().trim().toLowerCase();

        if (usuarioRepository.existsByUsernameIgnoreCase(username)) {
            throw new DuplicateResourceException("Ya existe un usuario con el username: " + username);
        }
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Ya existe un usuario con el correo: " + email);
        }

        passwordPolicyValidator.validate(request.password());
        Departamento departamento = buscarDepartamentoActivo(request.departamentoId());
        Set<Rol> roles = resolverRoles(request.roles());
        Usuario actor = currentUserService.getCurrentUser();

        Usuario usuario = Usuario.builder()
                .username(username)
                .email(email)
                .passwordHash(passwordEncoder.encode(request.password()))
                .nombres(request.nombres().trim())
                .apellidos(request.apellidos().trim())
                .departamento(departamento)
                .roles(roles)
                .puedeSubirDocumentos(request.puedeSubirDocumentos() != null
                        ? request.puedeSubirDocumentos() : Boolean.TRUE)
                .activo(Boolean.TRUE)
                .requiereCambioPassword(Boolean.TRUE)
                .build();

        Usuario guardado = usuarioRepository.save(usuario);
        auditService.registrarEvento(
                actor,
                actor.getUsername(),
                null,
                AuditAction.USUARIO_CREADO,
                "USUARIO",
                guardado.getId(),
                Map.of(
                        "usernameCreado", guardado.getUsername(),
                        "departamentoCodigo", departamento.getCodigo(),
                        "roles", roles.stream().map(Rol::getNombre).collect(Collectors.toCollection(TreeSet::new))
                )
        );

        return usuarioMapper.toResponse(guardado);
    }

    @Transactional
    public UsuarioResponse actualizar(Long id, UsuarioUpdateRequest request) {
        Usuario usuario = buscarNoEliminado(id);
        Usuario actor = currentUserService.getCurrentUser();
        String email = request.email().trim().toLowerCase();

        if (usuarioRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new DuplicateResourceException("Ya existe otro usuario con el correo: " + email);
        }

        Set<String> rolesAnteriores = usuario.getRoles().stream()
                .map(Rol::getNombre)
                .collect(Collectors.toCollection(TreeSet::new));

        Departamento departamento = buscarDepartamentoActivo(request.departamentoId());
        Set<Rol> rolesNuevos = resolverRoles(request.roles());
        Set<String> nombresRolesNuevos = rolesNuevos.stream()
                .map(Rol::getNombre)
                .collect(Collectors.toCollection(TreeSet::new));

        if (usuario.getId().equals(actor.getId()) && !rolesAnteriores.equals(nombresRolesNuevos)) {
            throw new BusinessRuleException("No puede modificar sus propios roles en sesión");
        }

        usuario.setEmail(email);
        usuario.setNombres(request.nombres().trim());
        usuario.setApellidos(request.apellidos().trim());
        usuario.setDepartamento(departamento);
        usuario.setRoles(rolesNuevos);
        if (request.puedeSubirDocumentos() != null) {
            usuario.setPuedeSubirDocumentos(request.puedeSubirDocumentos());
        }

        Usuario guardado = usuarioRepository.save(usuario);

        auditService.registrarEvento(
                actor,
                actor.getUsername(),
                null,
                AuditAction.USUARIO_ACTUALIZADO,
                "USUARIO",
                guardado.getId(),
                Map.of("usernameObjetivo", guardado.getUsername(), "departamentoCodigo", departamento.getCodigo())
        );

        if (!rolesAnteriores.equals(nombresRolesNuevos)) {
            auditService.registrarEvento(
                    actor,
                    actor.getUsername(),
                    null,
                    AuditAction.USUARIO_ROLES_MODIFICADOS,
                    "USUARIO",
                    guardado.getId(),
                    Map.of(
                            "usernameObjetivo", guardado.getUsername(),
                            "rolesAnteriores", rolesAnteriores,
                            "rolesNuevos", nombresRolesNuevos
                    )
            );
        }

        return usuarioMapper.toResponse(guardado);
    }

    @Transactional
    public UsuarioResponse cambiarEstado(Long id, boolean activo) {
        Usuario usuario = buscarNoEliminado(id);
        Usuario actual = currentUserService.getCurrentUser();
        if (!activo && usuario.getId().equals(actual.getId())) {
            throw new BusinessRuleException("No puede desactivar su propia cuenta en sesión");
        }
        usuario.setActivo(activo);
        Usuario guardado = usuarioRepository.save(usuario);

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                null,
                activo ? AuditAction.USUARIO_ACTIVADO : AuditAction.USUARIO_DESACTIVADO,
                "USUARIO",
                guardado.getId(),
                Map.of("usernameObjetivo", guardado.getUsername(), "activo", activo)
        );

        return usuarioMapper.toResponse(guardado);
    }

    @Transactional
    public void cambiarPassword(Long id, CambiarPasswordRequest request) {
        Usuario usuario = buscarNoEliminado(id);
        if (!passwordEncoder.matches(request.passwordActual(), usuario.getPasswordHash())) {
            throw new BusinessRuleException("La contraseña actual es incorrecta");
        }
        if (passwordEncoder.matches(request.passwordNueva(), usuario.getPasswordHash())) {
            throw new BusinessRuleException("La nueva contraseña debe ser diferente a la actual");
        }
        passwordPolicyValidator.validate(request.passwordNueva());

        usuario.setPasswordHash(passwordEncoder.encode(request.passwordNueva()));
        usuario.setRequiereCambioPassword(Boolean.FALSE);
        usuarioRepository.save(usuario);

        Usuario actor = currentUserService.getCurrentUser();
        auditService.registrarEvento(
                actor,
                actor.getUsername(),
                null,
                AuditAction.CAMBIO_PASSWORD,
                "USUARIO",
                usuario.getId(),
                Map.of("usernameObjetivo", usuario.getUsername())
        );
    }

    @Transactional
    public void eliminarLogico(Long id) {
        Usuario usuario = buscarNoEliminado(id);
        Usuario actual = currentUserService.getCurrentUser();
        if (usuario.getId().equals(actual.getId())) {
            throw new BusinessRuleException("No puede eliminar su propia cuenta en sesión");
        }
        usuario.setActivo(Boolean.FALSE);
        usuario.setEliminadoEn(LocalDateTime.now());
        usuarioRepository.save(usuario);

        auditService.registrarEvento(
                actual,
                actual.getUsername(),
                null,
                AuditAction.USUARIO_ELIMINADO,
                "USUARIO",
                usuario.getId(),
                Map.of("usernameObjetivo", usuario.getUsername())
        );
    }

    private Usuario buscarNoEliminado(Long id) {
        return usuarioRepository.findByIdAndEliminadoEnIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + id));
    }

    private Departamento buscarDepartamentoActivo(Long departamentoId) {
        Departamento depto = departamentoRepository.findByIdAndEliminadoEnIsNull(departamentoId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Departamento no encontrado con id: " + departamentoId));
        if (!Boolean.TRUE.equals(depto.getActivo())) {
            throw new BusinessRuleException("El departamento seleccionado se encuentra inactivo");
        }
        return depto;
    }

    private Set<Rol> resolverRoles(Set<String> roleNames) {
        Set<String> normalized = roleNames.stream()
                .map(r -> r.trim().toUpperCase())
                .collect(Collectors.toSet());

        List<Rol> encontrados = rolRepository.findAllByNombreIn(normalized);
        if (encontrados.size() != normalized.size()) {
            Set<String> existentes = encontrados.stream().map(Rol::getNombre).collect(Collectors.toSet());
            Set<String> faltantes = new HashSet<>(normalized);
            faltantes.removeAll(existentes);
            throw new ResourceNotFoundException("Roles no válidos: " + String.join(", ", faltantes));
        }
        return new HashSet<>(encontrados);
    }
}
