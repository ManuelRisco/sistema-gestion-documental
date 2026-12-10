-- ============================================================================
-- TECNOFILM S.A.C. - Sistema Integral de Gestión Documental
-- Archivo: database/03_ocr_analisis_preliminares.sql
-- Motor: MariaDB 10.4+ (XAMPP) / InnoDB / utf8mb4_unicode_ci
-- Descripción: Migración idempotente para persistir en MariaDB los resultados
--              de análisis preliminares OCR sin depender de caché en RAM.
-- ============================================================================

SET NAMES utf8mb4;
SET SQL_MODE = 'STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
SET FOREIGN_KEY_CHECKS = 1;

USE tecnofilm_gestion_documental;

CREATE TABLE IF NOT EXISTS ocr_analisis_preliminares (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    analysis_id         VARCHAR(36)     NOT NULL,
    usuario_id          BIGINT UNSIGNED NOT NULL,
    sha256              CHAR(64)        NOT NULL,
    nombre_original     VARCHAR(255)    NULL,
    tipo_mime           VARCHAR(120)    NULL,
    metodo_extraccion   ENUM('NINGUNO', 'TEXTO_NATIVO', 'OCR_TESSERACT', 'MIXTO')
                                        NOT NULL DEFAULT 'NINGUNO',
    texto_extraido      LONGTEXT        NULL,
    paginas_procesadas  INT UNSIGNED    NOT NULL DEFAULT 0,
    confianza_promedio  DECIMAL(5,2)    NULL,
    consumido           TINYINT(1)      NOT NULL DEFAULT 0,
    consumido_en        DATETIME        NULL,
    documento_id        BIGINT UNSIGNED NULL,
    creado_en           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_ocr_analisis_preliminares PRIMARY KEY (id),
    CONSTRAINT uq_ocr_analisis_uuid UNIQUE (analysis_id),
    CONSTRAINT fk_ocr_analisis_usuario FOREIGN KEY (usuario_id)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_ocr_analisis_documento FOREIGN KEY (documento_id)
        REFERENCES documentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_ocr_analisis_confianza CHECK (confianza_promedio IS NULL OR (confianza_promedio >= 0.00 AND confianza_promedio <= 100.00)),
    CONSTRAINT chk_ocr_analisis_consumido CHECK (consumido IN (0, 1)),
    KEY idx_ocr_analisis_usuario_sha256 (usuario_id, sha256, creado_en),
    KEY idx_ocr_analisis_sha256 (sha256, creado_en),
    KEY idx_ocr_analisis_consumido_creado (consumido, creado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
