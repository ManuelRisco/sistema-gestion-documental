package com.tecnofilm.gestiondocumental.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "secuencias_codigo")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SecuenciaCodigo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "departamento_id", nullable = false)
    private Departamento departamento;

    @Column(name = "anio", nullable = false)
    private Short anio;

    @Builder.Default
    @Column(name = "ultimo_correlativo", nullable = false)
    private Integer ultimoCorrelativo = 0;

    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;

    @PrePersist
    @PreUpdate
    protected void touch() {
        actualizadoEn = LocalDateTime.now();
        if (ultimoCorrelativo == null) {
            ultimoCorrelativo = 0;
        }
    }
}
