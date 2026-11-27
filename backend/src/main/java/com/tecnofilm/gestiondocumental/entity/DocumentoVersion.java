package com.tecnofilm.gestiondocumental.entity;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Table(name = "documento_versiones")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DocumentoVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false)
    private Documento documento;

    @Column(name = "numero_version", nullable = false)
    private Integer numeroVersion;

    @Column(name = "nombre_original", nullable = false, length = 255)
    private String nombreOriginal;

    @Column(name = "nombre_interno", nullable = false, unique = true, length = 120)
    private String nombreInterno;

    @Column(name = "ruta_relativa", nullable = false, unique = true, length = 300)
    private String rutaRelativa;

    @Column(name = "tipo_mime", nullable = false, length = 120)
    private String tipoMime;

    @Column(name = "extension", nullable = false, length = 15)
    private String extension;

    @Column(name = "tamano_bytes", nullable = false)
    private Long tamanoBytes;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sha256", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String sha256;

    @Column(name = "comentario_version", length = 500)
    private String comentarioVersion;

    @Builder.Default
    @Column(name = "es_actual", nullable = false)
    private Boolean esActual = Boolean.TRUE;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "estado_antivirus", nullable = false,
            columnDefinition = "ENUM('NO_ESCANEADO','PENDIENTE','LIMPIO','INFECTADO','ERROR')")
    private EstadoAntivirus estadoAntivirus = EstadoAntivirus.NO_ESCANEADO;

    @Column(name = "antivirus_escaneado_en")
    private LocalDateTime antivirusEscaneadoEn;

    @Column(name = "antivirus_detalle", length = 255)
    private String antivirusDetalle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subido_por", nullable = false)
    private Usuario subidoPor;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private LocalDateTime creadoEn;

    @PrePersist
    protected void onCreate() {
        if (creadoEn == null) {
            creadoEn = LocalDateTime.now();
        }
        if (esActual == null) {
            esActual = Boolean.TRUE;
        }
        if (estadoAntivirus == null) {
            estadoAntivirus = EstadoAntivirus.NO_ESCANEADO;
        }
    }
}
