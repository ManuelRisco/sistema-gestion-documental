package com.tecnofilm.gestiondocumental.entity;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoDocumento;
import com.tecnofilm.gestiondocumental.entity.enums.NivelConfidencialidad;
import com.tecnofilm.gestiondocumental.entity.enums.OrigenRegistro;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "documentos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Documento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "codigo", nullable = false, unique = true, length = 40)
    private String codigo;

    @Column(name = "nombre", nullable = false, length = 200)
    private String nombre;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categoria_id", nullable = false)
    private CategoriaDocumento categoria;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "departamento_id", nullable = false)
    private Departamento departamento;

    @Column(name = "fecha_documento", nullable = false)
    private LocalDate fechaDocumento;

    @Column(name = "numero_documento", length = 80)
    private String numeroDocumento;

    @Column(name = "proveedor", length = 180)
    private String proveedor;

    @Column(name = "ruc_emisor", length = 20)
    private String rucEmisor;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "nivel_confidencialidad", nullable = false,
            columnDefinition = "ENUM('PUBLICO_INTERNO','DEPARTAMENTAL','CONFIDENCIAL','RESTRINGIDO')")
    private NivelConfidencialidad nivelConfidencialidad = NivelConfidencialidad.DEPARTAMENTAL;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false,
            columnDefinition = "ENUM('ACTIVO','ARCHIVADO','ELIMINADO')")
    private EstadoDocumento estado = EstadoDocumento.ACTIVO;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "origen_registro", nullable = false,
            columnDefinition = "ENUM('DIGITALIZACION_HISTORICA','NUEVO_DOCUMENTO')")
    private OrigenRegistro origenRegistro = OrigenRegistro.NUEVO_DOCUMENTO;

    @Builder.Default
    @Column(name = "conservar_original_fisico", nullable = false)
    private Boolean conservarOriginalFisico = Boolean.FALSE;

    @Column(name = "ubicacion_fisica", length = 200)
    private String ubicacionFisica;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "metadatos_extra", columnDefinition = "LONGTEXT")
    private String metadatosExtra;

    @Builder.Default
    @Column(name = "version_actual", nullable = false)
    private Integer versionActual = 1;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registrado_por", nullable = false)
    private Usuario registradoPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "modificado_por")
    private Usuario modificadoPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "eliminado_por")
    private Usuario eliminadoPor;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private LocalDateTime creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    @Column(name = "eliminado_en")
    private LocalDateTime eliminadoEn;

    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "documento_etiquetas",
            joinColumns = @JoinColumn(name = "documento_id"),
            inverseJoinColumns = @JoinColumn(name = "etiqueta_id")
    )
    private Set<Etiqueta> etiquetas = new HashSet<>();

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (creadoEn == null) {
            creadoEn = now;
        }
        actualizadoEn = now;
        if (nivelConfidencialidad == null) {
            nivelConfidencialidad = NivelConfidencialidad.DEPARTAMENTAL;
        }
        if (estado == null) {
            estado = EstadoDocumento.ACTIVO;
        }
        if (origenRegistro == null) {
            origenRegistro = OrigenRegistro.NUEVO_DOCUMENTO;
        }
        if (conservarOriginalFisico == null) {
            conservarOriginalFisico = Boolean.FALSE;
        }
        if (versionActual == null) {
            versionActual = 1;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        actualizadoEn = LocalDateTime.now();
    }
}
