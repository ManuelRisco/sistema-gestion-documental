package com.tecnofilm.gestiondocumental.dto.documento;

import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Set;

public record DocumentoUpdateRequest(
        @NotBlank(message = "El nombre del documento es obligatorio")
        @Size(max = 200, message = "El nombre no debe exceder 200 caracteres")
        String nombre,

        String descripcion,

        @NotNull(message = "La categoría del documento es obligatoria")
        Long categoriaId,

        @NotNull(message = "La fecha del documento es obligatoria")
        LocalDate fechaDocumento,

        @Size(max = 80, message = "El número de documento no debe exceder 80 caracteres")
        String numeroDocumento,

        @Size(max = 180, message = "El proveedor o entidad emisora no debe exceder 180 caracteres")
        String proveedor,

        @Pattern(regexp = "^$|^[0-9]{8,20}$", message = "El RUC debe contener entre 8 y 20 dígitos numéricos")
        String rucEmisor,

        @NotNull(message = "El nivel de confidencialidad es obligatorio")
        NivelConfidencialidad nivelConfidencialidad,

        Boolean conservarOriginalFisico,

        @Size(max = 200, message = "La ubicación física no debe exceder 200 caracteres")
        String ubicacionFisica,

        String metadatosExtra,

        Set<Long> etiquetaIds
) {
}
