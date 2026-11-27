-- ============================================================================
-- TECNOFILM S.A.C. - Sistema Integral de Gestión Documental
-- Archivo: database/03_ocr_correccion_migration.sql
-- Descripción: Migración idempotente para conservar el texto OCR original
--              (texto_extraido) separado del texto corregido manualmente
--              (texto_corregido) con su índice FULLTEXT.
-- ============================================================================

SET NAMES utf8mb4;
USE tecnofilm_gestion_documental;

ALTER TABLE ocr_resultados
    ADD COLUMN IF NOT EXISTS texto_corregido LONGTEXT NULL AFTER texto_extraido;

ALTER TABLE ocr_resultados
    ADD FULLTEXT INDEX IF NOT EXISTS ft_ocr_texto_corregido (texto_corregido);
