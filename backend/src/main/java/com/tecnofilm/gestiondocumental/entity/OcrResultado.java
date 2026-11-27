package com.tecnofilm.gestiondocumental.entity;

import com.tecnofilm.gestiondocumental.entity.enums.EstadoOcr;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "ocr_resultados")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OcrResultado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false)
    private Documento documento;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "version_id", nullable = false, unique = true)
    private DocumentoVersion version;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false,
            columnDefinition = "ENUM('PENDIENTE','PROCESANDO','COMPLETADO','ERROR')")
    private EstadoOcr estado = EstadoOcr.PENDIENTE;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_extraccion", nullable = false,
            columnDefinition = "ENUM('NINGUNO','TEXTO_NATIVO','OCR_TESSERACT','MIXTO')")
    private MetodoExtraccionOcr metodoExtraccion = MetodoExtraccionOcr.NINGUNO;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "texto_extraido", columnDefinition = "LONGTEXT")
    private String textoExtraido;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "texto_corregido", columnDefinition = "LONGTEXT")
    private String textoCorregido;

    @Builder.Default
    @Column(name = "idioma", nullable = false, length = 20)
    private String idioma = "spa";

    @Builder.Default
    @Column(name = "paginas_procesadas", nullable = false)
    private Integer paginasProcesadas = 0;

    @Column(name = "confianza_promedio", precision = 5, scale = 2)
    private BigDecimal confianzaPromedio;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "mensaje_error", columnDefinition = "TEXT")
    private String mensajeError;

    @Builder.Default
    @Column(name = "intentos", nullable = false)
    private Integer intentos = 0;

    @Builder.Default
    @Column(name = "revisado_manualmente", nullable = false)
    private Boolean revisadoManualmente = Boolean.FALSE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "revisado_por")
    private Usuario revisadoPor;

    @Column(name = "revisado_en")
    private LocalDateTime revisadoEn;

    @Column(name = "iniciado_en")
    private LocalDateTime iniciadoEn;

    @Column(name = "completado_en")
    private LocalDateTime completadoEn;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private LocalDateTime creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (creadoEn == null) {
            creadoEn = now;
        }
        actualizadoEn = now;
        if (estado == null) {
            estado = EstadoOcr.PENDIENTE;
        }
        if (metodoExtraccion == null) {
            metodoExtraccion = MetodoExtraccionOcr.NINGUNO;
        }
        if (idioma == null) {
            idioma = "spa";
        }
        if (paginasProcesadas == null) {
            paginasProcesadas = 0;
        }
        if (intentos == null) {
            intentos = 0;
        }
        if (revisadoManualmente == null) {
            revisadoManualmente = Boolean.FALSE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        actualizadoEn = LocalDateTime.now();
    }
}
