package com.tecnofilm.gestiondocumental.service;

import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoRequest;
import com.tecnofilm.gestiondocumental.dto.departamento.DepartamentoResponse;
import com.tecnofilm.gestiondocumental.entity.Departamento;
import com.tecnofilm.gestiondocumental.entity.SecuenciaCodigo;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.DuplicateResourceException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import com.tecnofilm.gestiondocumental.mapper.DepartamentoMapper;
import com.tecnofilm.gestiondocumental.repository.DepartamentoRepository;
import com.tecnofilm.gestiondocumental.repository.DocumentoRepository;
import com.tecnofilm.gestiondocumental.repository.SecuenciaCodigoRepository;
import com.tecnofilm.gestiondocumental.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DepartamentoService {

    private final DepartamentoRepository departamentoRepository;
    private final UsuarioRepository usuarioRepository;
    private final DocumentoRepository documentoRepository;
    private final SecuenciaCodigoRepository secuenciaCodigoRepository;
    private final DepartamentoMapper departamentoMapper;

    @Transactional(readOnly = true)
    public List<DepartamentoResponse> listar(boolean soloActivos) {
        List<Departamento> lista = soloActivos
                ? departamentoRepository.findAllByActivoTrueAndEliminadoEnIsNullOrderByNombreAsc()
                : departamentoRepository.findAllByEliminadoEnIsNullOrderByNombreAsc();
        return lista.stream().map(departamentoMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public DepartamentoResponse obtenerPorId(Long id) {
        return departamentoMapper.toResponse(buscarActivoONoEliminado(id));
    }

    @Transactional
    public DepartamentoResponse crear(DepartamentoRequest request) {
        String codigo = request.codigo().trim().toUpperCase();
        String nombre = request.nombre().trim();

        if (departamentoRepository.existsByCodigoIgnoreCase(codigo)) {
            throw new DuplicateResourceException("Ya existe un departamento con el código: " + codigo);
        }
        if (departamentoRepository.existsByNombreIgnoreCase(nombre)) {
            throw new DuplicateResourceException("Ya existe un departamento con el nombre: " + nombre);
        }

        Departamento departamento = Departamento.builder()
                .codigo(codigo)
                .nombre(nombre)
                .descripcion(trimToNull(request.descripcion()))
                .activo(Boolean.TRUE)
                .build();

        Departamento guardado = departamentoRepository.save(departamento);

        short anioActual = (short) LocalDate.now().getYear();
        secuenciaCodigoRepository.save(SecuenciaCodigo.builder()
                .departamento(guardado)
                .anio(anioActual)
                .ultimoCorrelativo(0)
                .build());

        return departamentoMapper.toResponse(guardado);
    }

    @Transactional
    public DepartamentoResponse actualizar(Long id, DepartamentoRequest request) {
        Departamento departamento = buscarActivoONoEliminado(id);
        String codigo = request.codigo().trim().toUpperCase();
        String nombre = request.nombre().trim();

        if (departamentoRepository.existsByCodigoIgnoreCaseAndIdNot(codigo, id)) {
            throw new DuplicateResourceException("Ya existe otro departamento con el código: " + codigo);
        }
        if (departamentoRepository.existsByNombreIgnoreCaseAndIdNot(nombre, id)) {
            throw new DuplicateResourceException("Ya existe otro departamento con el nombre: " + nombre);
        }

        departamento.setCodigo(codigo);
        departamento.setNombre(nombre);
        departamento.setDescripcion(trimToNull(request.descripcion()));

        return departamentoMapper.toResponse(departamentoRepository.save(departamento));
    }

    @Transactional
    public DepartamentoResponse cambiarEstado(Long id, boolean activo) {
        Departamento departamento = buscarActivoONoEliminado(id);
        departamento.setActivo(activo);
        return departamentoMapper.toResponse(departamentoRepository.save(departamento));
    }

    @Transactional
    public void eliminarLogico(Long id) {
        Departamento departamento = buscarActivoONoEliminado(id);
        if (usuarioRepository.countByDepartamentoIdAndEliminadoEnIsNull(id) > 0) {
            throw new BusinessRuleException(
                    "No se puede eliminar el departamento porque tiene usuarios activos asociados");
        }
        if (documentoRepository.countByDepartamentoIdAndEstadoNot(id, EstadoDocumento.ELIMINADO) > 0) {
            throw new BusinessRuleException(
                    "No se puede eliminar el departamento porque tiene documentos registrados");
        }
        departamento.setActivo(Boolean.FALSE);
        departamento.setEliminadoEn(LocalDateTime.now());
        departamentoRepository.save(departamento);
    }

    private Departamento buscarActivoONoEliminado(Long id) {
        return departamentoRepository.findByIdAndEliminadoEnIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Departamento no encontrado con id: " + id));
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
