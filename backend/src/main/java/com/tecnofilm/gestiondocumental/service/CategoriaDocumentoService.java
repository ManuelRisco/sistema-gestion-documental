package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaRequest;
import com.tecnofilm.gestiondocumental.dto.categoria.CategoriaResponse;
import com.tecnofilm.gestiondocumental.entity.CategoriaDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.DuplicateResourceException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.mapper.CategoriaMapper;
import com.tecnofilm.gestiondocumental.repository.CategoriaDocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoriaDocumentoService {

    private final CategoriaDocumentoRepository categoriaRepository;
    private final DocumentoRepository documentoRepository;
    private final CategoriaMapper categoriaMapper;

    @Transactional(readOnly = true)
    public List<CategoriaResponse> listar(boolean soloActivas) {
        List<CategoriaDocumento> lista = soloActivas
                ? categoriaRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc()
                : categoriaRepository.findAllByEliminadoEnIsNullOrderByNombreAsc();
        return lista.stream().map(categoriaMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public CategoriaResponse obtenerPorId(Long id) {
        return categoriaMapper.toResponse(buscarNoEliminada(id));
    }

    @Transactional
    public CategoriaResponse crear(CategoriaRequest request) {
        String codigo = request.codigo().trim().toUpperCase();
        String nombre = request.nombre().trim();

        if (categoriaRepository.existsByCodigoIgnoreCase(codigo)) {
            throw new DuplicateResourceException("Ya existe una categoría con el código: " + codigo);
        }
        if (categoriaRepository.existsByNombreIgnoreCase(nombre)) {
            throw new DuplicateResourceException("Ya existe una categoría con el nombre: " + nombre);
        }

        CategoriaDocumento categoria = CategoriaDocumento.builder()
                .codigo(codigo)
                .nombre(nombre)
                .descripcion(trimToNull(request.descripcion()))
                .requiereOcrPorDefecto(request.requiereOcrPorDefecto() != null
                        ? request.requiereOcrPorDefecto() : Boolean.TRUE)
                .activo(Boolean.TRUE)
                .build();

        return categoriaMapper.toResponse(categoriaRepository.save(categoria));
    }

    @Transactional
    public CategoriaResponse actualizar(Long id, CategoriaRequest request) {
        CategoriaDocumento categoria = buscarNoEliminada(id);
        String codigo = request.codigo().trim().toUpperCase();
        String nombre = request.nombre().trim();

        if (categoriaRepository.existsByCodigoIgnoreCaseAndIdNot(codigo, id)) {
            throw new DuplicateResourceException("Ya existe otra categoría con el código: " + codigo);
        }
        if (categoriaRepository.existsByNombreIgnoreCaseAndIdNot(nombre, id)) {
            throw new DuplicateResourceException("Ya existe otra categoría con el nombre: " + nombre);
        }

        categoria.setCodigo(codigo);
        categoria.setNombre(nombre);
        categoria.setDescripcion(trimToNull(request.descripcion()));
        if (request.requiereOcrPorDefecto() != null) {
            categoria.setRequiereOcrPorDefecto(request.requiereOcrPorDefecto());
        }

        return categoriaMapper.toResponse(categoriaRepository.save(categoria));
    }

    @Transactional
    public CategoriaResponse cambiarEstado(Long id, boolean activo) {
        CategoriaDocumento categoria = buscarNoEliminada(id);
        categoria.setActivo(activo);
        return categoriaMapper.toResponse(categoriaRepository.save(categoria));
    }

    @Transactional
    public void eliminarLogico(Long id) {
        CategoriaDocumento categoria = buscarNoEliminada(id);
        if (documentoRepository.countByCategoriaIdAndEstadoNot(id, EstadoDocumento.ELIMINADO) > 0) {
            throw new BusinessRuleException(
                    "No se puede eliminar la categoría porque tiene documentos registrados");
        }
        categoria.setActivo(Boolean.FALSE);
        categoria.setEliminadoEn(LocalDateTime.now());
        categoriaRepository.save(categoria);
    }

    private CategoriaDocumento buscarNoEliminada(Long id) {
        return categoriaRepository.findByIdAndEliminadoEnIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categoría documental no encontrada con id: " + id));
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
