package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.documento.EtiquetaResumenResponse;
import com.tecnofilm.gestiondocumental.repository.EtiquetaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EtiquetaService {

    private final EtiquetaRepository etiquetaRepository;

    @Transactional(readOnly = true)
    public List<EtiquetaResumenResponse> listarActivas() {
        return etiquetaRepository.findAllByActivoTrueOrderByNombreAsc().stream()
                .map(etiqueta -> new EtiquetaResumenResponse(
                        etiqueta.getId(),
                        etiqueta.getNombre(),
                        etiqueta.getColorHex()
                ))
                .toList();
    }
}
