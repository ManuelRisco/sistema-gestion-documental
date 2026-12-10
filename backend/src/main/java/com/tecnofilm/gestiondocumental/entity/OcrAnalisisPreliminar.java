package com.tecnofilm.gestiondocumental.entity;

import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "ocr_analisis_preliminares")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OcrAnalisisPreliminar {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "analysis_id", nullable = false, unique = true, length = 36)
    private String analysisId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sha256", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String sha256;

    @Column(name = "nombre_original", length = 255)
    private String nombreOriginal;

    @Column(name = "tipo_mime", length = 120)
    private String tipoMime;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_extraccion", nullable = false,
            columnDefinition = "ENUM('NINGUNO','TEXTO_NATIVO','OCR_TESSERACT','MIXTO')")
    private MetodoExtraccionOcr metodoExtraccion = MetodoExtraccionOcr.NINGUNO;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "texto_extraido", columnDefinition = "LONGTEXT")
    private String textoExtraido;

    @Builder.Default
    @Column(name = "paginas_procesadas", nullable = false)
    private Integer paginasProcesadas = 0;

    @Column(name = "confianza_promedio", precision = 5, scale = 2)
    private BigDecimal confianzaPromedio;

    @Builder.Default
    @Column(name = "consumido", nullable = false)
    private Boolean consumido = Boolean.FALSE;

    @Column(name = "consumido_en")
    private LocalDateTime consumidoEn;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "documento_id")
    private Documento documento;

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
        if (metodoExtraccion == null) {
            metodoExtraccion = MetodoExtraccionOcr.NINGUNO;
        }
        if (paginasProcesadas == null) {
            paginasProcesadas = 0;
        }
        if (consumido == null) {
            consumido = Boolean.FALSE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        actualizadoEn = LocalDateTime.now();
    }
}
