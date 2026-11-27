package com.tecnofilm.gestiondocumental.repository;

import com.tecnofilm.gestiondocumental.entity.SecuenciaCodigo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SecuenciaCodigoRepository extends JpaRepository<SecuenciaCodigo, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SecuenciaCodigo s WHERE s.departamento.id = :departamentoId AND s.anio = :anio")
    Optional<SecuenciaCodigo> findForUpdateByDepartamentoIdAndAnio(
            @Param("departamentoId") Long departamentoId,
            @Param("anio") Short anio
    );
}
