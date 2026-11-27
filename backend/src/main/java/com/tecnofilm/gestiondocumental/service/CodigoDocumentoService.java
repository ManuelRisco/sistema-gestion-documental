package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.SecuenciaCodigo;
import com.tecnofilm.gestiondocumental.repository.SecuenciaCodigoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Genera códigos correlativos únicos por departamento y año usando bloqueo pesimista
 * (SELECT ... FOR UPDATE) en secuencias_codigo para garantizar seguridad ante concurrencia.
 */
@Service
@RequiredArgsConstructor
public class CodigoDocumentoService {

    private final SecuenciaCodigoRepository secuenciaCodigoRepository;

    @Transactional
    public String generarSiguienteCodigo(Departamento departamento, short anio) {
        SecuenciaCodigo secuencia = secuenciaCodigoRepository
                .findForUpdateByDepartamentoIdAndAnio(departamento.getId(), anio)
                .orElseGet(() -> secuenciaCodigoRepository.saveAndFlush(
                        SecuenciaCodigo.builder()
                                .departamento(departamento)
                                .anio(anio)
                                .ultimoCorrelativo(0)
                                .build()
                ));

        int siguiente = secuencia.getUltimoCorrelativo() + 1;
        secuencia.setUltimoCorrelativo(siguiente);
        secuenciaCodigoRepository.save(secuencia);

        return String.format("DOC-%s-%d-%05d",
                departamento.getCodigo().toUpperCase(),
                anio,
                siguiente);
    }
}
