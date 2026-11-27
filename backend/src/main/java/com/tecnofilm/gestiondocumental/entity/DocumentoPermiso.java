package com.tecnofilm.gestiondocumental.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "documento_permisos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DocumentoPermiso {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false)
    private Documento documento;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "departamento_id")
    private Departamento departamento;

    @Builder.Default
    @Column(name = "puede_ver", nullable = false)
    private Boolean puedeVer = Boolean.TRUE;

    @Builder.Default
    @Column(name = "puede_descargar", nullable = false)
    private Boolean puedeDescargar = Boolean.TRUE;

    @Builder.Default
    @Column(name = "puede_editar", nullable = false)
    private Boolean puedeEditar = Boolean.FALSE;

    @Column(name = "motivo", length = 255)
    private String motivo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "otorgado_por", nullable = false)
    private Usuario otorgadoPor;

    @Column(name = "expira_en")
    private LocalDateTime expiraEn;

    @Builder.Default
    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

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
        if (puedeVer == null) {
            puedeVer = Boolean.TRUE;
        }
        if (puedeDescargar == null) {
            puedeDescargar = Boolean.TRUE;
        }
        if (puedeEditar == null) {
            puedeEditar = Boolean.FALSE;
        }
        if (activo == null) {
            activo = Boolean.TRUE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        actualizadoEn = LocalDateTime.now();
    }
}
