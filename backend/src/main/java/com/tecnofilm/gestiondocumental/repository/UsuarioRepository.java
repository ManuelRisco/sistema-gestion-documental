package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.Usuario;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    @EntityGraph(attributePaths = {"departamento"})
    List<Usuario> findAllByActivoTrueAndEliminadoEnIsNullOrderByUsernameAsc();

    @EntityGraph(attributePaths = {"departamento", "roles"})
    Page<Usuario> findAllByEliminadoEnIsNull(Pageable pageable);

    @EntityGraph(attributePaths = {"departamento", "roles"})
    Page<Usuario> findAllByDepartamentoIdAndEliminadoEnIsNull(Long departamentoId, Pageable pageable);

    @EntityGraph(attributePaths = {"departamento", "roles"})
    Optional<Usuario> findByIdAndEliminadoEnIsNull(Long id);

    @EntityGraph(attributePaths = {"departamento", "roles"})
    Optional<Usuario> findByUsernameAndEliminadoEnIsNull(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    long countByDepartamentoIdAndEliminadoEnIsNull(Long departamentoId);
}
