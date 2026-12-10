-- ============================================================================
-- TECNOFILM S.A.C. - Sistema Integral de Gestión Documental
-- Archivo: database/01_schema.sql
-- Motor: MariaDB 10.4+ (XAMPP) / InnoDB / utf8mb4_unicode_ci
-- Descripción: Creación idempotente de la base de datos, 14 tablas,
--              restricciones de integridad, índices y triggers de inmutabilidad.
-- ============================================================================

SET NAMES utf8mb4;
SET SQL_MODE = 'STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
SET FOREIGN_KEY_CHECKS = 1;

CREATE DATABASE IF NOT EXISTS tecnofilm_gestion_documental
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE tecnofilm_gestion_documental;

-- ============================================================================
-- 1. DEPARTAMENTOS
-- Áreas organizacionales responsables de usuarios y documentos.
-- ============================================================================
CREATE TABLE IF NOT EXISTS departamentos (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    codigo          VARCHAR(15)     NOT NULL,
    nombre          VARCHAR(100)    NOT NULL,
    descripcion     VARCHAR(255)    NULL,
    activo          TINYINT(1)      NOT NULL DEFAULT 1,
    creado_en       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    eliminado_en    DATETIME        NULL,
    CONSTRAINT pk_departamentos PRIMARY KEY (id),
    CONSTRAINT uq_departamentos_codigo UNIQUE (codigo),
    CONSTRAINT uq_departamentos_nombre UNIQUE (nombre),
    CONSTRAINT chk_departamentos_activo CHECK (activo IN (0, 1)),
    KEY idx_departamentos_activo (activo, eliminado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 2. ROLES
-- Catálogo de roles de seguridad (ADMIN_TI, RESPONSABLE_AREA, EMPLEADO).
-- ============================================================================
CREATE TABLE IF NOT EXISTS roles (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre          VARCHAR(50)     NOT NULL,
    descripcion     VARCHAR(255)    NOT NULL,
    creado_en       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uq_roles_nombre UNIQUE (nombre)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 3. USUARIOS
-- Cuentas de acceso asociadas a un departamento. Contraseñas siempre en BCrypt.
-- ============================================================================
CREATE TABLE IF NOT EXISTS usuarios (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    username                VARCHAR(60)     NOT NULL,
    email                   VARCHAR(120)    NOT NULL,
    password_hash           VARCHAR(100)    NOT NULL,
    nombres                 VARCHAR(100)    NOT NULL,
    apellidos               VARCHAR(100)    NOT NULL,
    departamento_id         BIGINT UNSIGNED NOT NULL,
    puede_subir_documentos  TINYINT(1)      NOT NULL DEFAULT 1,
    activo                  TINYINT(1)      NOT NULL DEFAULT 1,
    requiere_cambio_password TINYINT(1)     NOT NULL DEFAULT 0,
    ultimo_acceso           DATETIME        NULL,
    creado_en               DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    eliminado_en            DATETIME        NULL,
    CONSTRAINT pk_usuarios PRIMARY KEY (id),
    CONSTRAINT uq_usuarios_username UNIQUE (username),
    CONSTRAINT uq_usuarios_email UNIQUE (email),
    CONSTRAINT fk_usuarios_departamento FOREIGN KEY (departamento_id)
        REFERENCES departamentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_usuarios_puede_subir CHECK (puede_subir_documentos IN (0, 1)),
    CONSTRAINT chk_usuarios_activo CHECK (activo IN (0, 1)),
    CONSTRAINT chk_usuarios_cambio_pwd CHECK (requiere_cambio_password IN (0, 1)),
    KEY idx_usuarios_departamento (departamento_id),
    KEY idx_usuarios_activo (activo, eliminado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 4. USUARIOS_ROLES
-- Relación N:M entre usuarios y roles.
-- ============================================================================
CREATE TABLE IF NOT EXISTS usuarios_roles (
    usuario_id      BIGINT UNSIGNED NOT NULL,
    rol_id          BIGINT UNSIGNED NOT NULL,
    asignado_en     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_usuarios_roles PRIMARY KEY (usuario_id, rol_id),
    CONSTRAINT fk_ur_usuario FOREIGN KEY (usuario_id)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_ur_rol FOREIGN KEY (rol_id)
        REFERENCES roles (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    KEY idx_usuarios_roles_rol (rol_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 5. CATEGORIAS_DOCUMENTO
-- Clasificación documental corporativa.
-- ============================================================================
CREATE TABLE IF NOT EXISTS categorias_documento (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    codigo                  VARCHAR(20)     NOT NULL,
    nombre                  VARCHAR(100)    NOT NULL,
    descripcion             VARCHAR(255)    NULL,
    requiere_ocr_por_defecto TINYINT(1)     NOT NULL DEFAULT 1,
    activo                  TINYINT(1)      NOT NULL DEFAULT 1,
    creado_en               DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    eliminado_en            DATETIME        NULL,
    CONSTRAINT pk_categorias_documento PRIMARY KEY (id),
    CONSTRAINT uq_categorias_codigo UNIQUE (codigo),
    CONSTRAINT uq_categorias_nombre UNIQUE (nombre),
    CONSTRAINT chk_categorias_ocr CHECK (requiere_ocr_por_defecto IN (0, 1)),
    CONSTRAINT chk_categorias_activo CHECK (activo IN (0, 1)),
    KEY idx_categorias_activo (activo, eliminado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 6. DOCUMENTOS
-- Registro maestro de metadatos documentales (sin binarios BLOB).
-- ============================================================================
CREATE TABLE IF NOT EXISTS documentos (
    id                          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    codigo                      VARCHAR(40)     NOT NULL,
    nombre                      VARCHAR(200)    NOT NULL,
    descripcion                 TEXT            NULL,
    categoria_id                BIGINT UNSIGNED NOT NULL,
    departamento_id             BIGINT UNSIGNED NOT NULL,
    fecha_documento             DATE            NOT NULL,
    numero_documento            VARCHAR(80)     NULL,
    proveedor                   VARCHAR(180)    NULL,
    ruc_emisor                  VARCHAR(20)     NULL,
    nivel_confidencialidad      ENUM('PUBLICO_INTERNO', 'DEPARTAMENTAL', 'CONFIDENCIAL', 'RESTRINGIDO')
                                                NOT NULL DEFAULT 'DEPARTAMENTAL',
    estado                      ENUM('ACTIVO', 'ARCHIVADO', 'ELIMINADO')
                                                NOT NULL DEFAULT 'ACTIVO',
    origen_registro             ENUM('DIGITALIZACION_HISTORICA', 'NUEVO_DOCUMENTO')
                                                NOT NULL DEFAULT 'NUEVO_DOCUMENTO',
    conservar_original_fisico   TINYINT(1)      NOT NULL DEFAULT 0,
    ubicacion_fisica            VARCHAR(200)    NULL,
    metadatos_extra             LONGTEXT        NULL,
    version_actual              INT UNSIGNED    NOT NULL DEFAULT 1,
    registrado_por              BIGINT UNSIGNED NOT NULL,
    modificado_por              BIGINT UNSIGNED NULL,
    eliminado_por               BIGINT UNSIGNED NULL,
    creado_en                   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    eliminado_en                DATETIME        NULL,
    CONSTRAINT pk_documentos PRIMARY KEY (id),
    CONSTRAINT uq_documentos_codigo UNIQUE (codigo),
    CONSTRAINT fk_documentos_categoria FOREIGN KEY (categoria_id)
        REFERENCES categorias_documento (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_documentos_departamento FOREIGN KEY (departamento_id)
        REFERENCES departamentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_documentos_registrador FOREIGN KEY (registrado_por)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_documentos_modificador FOREIGN KEY (modificado_por)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_documentos_eliminador FOREIGN KEY (eliminado_por)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_documentos_conservar CHECK (conservar_original_fisico IN (0, 1)),
    CONSTRAINT chk_documentos_version CHECK (version_actual >= 1),
    CONSTRAINT chk_documentos_metadatos_json CHECK (metadatos_extra IS NULL OR JSON_VALID(metadatos_extra)),
    KEY idx_doc_depto_estado (departamento_id, estado, eliminado_en),
    KEY idx_doc_categoria_estado (categoria_id, estado),
    KEY idx_doc_confidencialidad (nivel_confidencialidad, departamento_id),
    KEY idx_doc_fecha_documento (fecha_documento),
    KEY idx_doc_numero (numero_documento),
    KEY idx_doc_ruc (ruc_emisor),
    KEY idx_doc_proveedor (proveedor),
    KEY idx_doc_nombre (nombre),
    KEY idx_doc_registrador (registrado_por),
    KEY idx_doc_creado_en (creado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 7. DOCUMENTO_VERSIONES
-- Historial inmutable de archivos físicos asociados a cada documento.
-- Incluye seguimiento de estado de análisis antivirus previo a producción.
-- ============================================================================
CREATE TABLE IF NOT EXISTS documento_versiones (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    documento_id            BIGINT UNSIGNED NOT NULL,
    numero_version          INT UNSIGNED    NOT NULL,
    nombre_original         VARCHAR(255)    NOT NULL,
    nombre_interno          VARCHAR(120)    NOT NULL,
    ruta_relativa           VARCHAR(300)    NOT NULL,
    tipo_mime               VARCHAR(120)    NOT NULL,
    extension               VARCHAR(15)     NOT NULL,
    tamano_bytes            BIGINT UNSIGNED NOT NULL,
    sha256                  CHAR(64)        NOT NULL,
    comentario_version      VARCHAR(500)    NULL,
    es_actual               TINYINT(1)      NOT NULL DEFAULT 1,
    estado_antivirus        ENUM('NO_ESCANEADO', 'PENDIENTE', 'LIMPIO', 'INFECTADO', 'ERROR')
                                            NOT NULL DEFAULT 'NO_ESCANEADO',
    antivirus_escaneado_en  DATETIME        NULL,
    antivirus_detalle       VARCHAR(255)    NULL,
    subido_por              BIGINT UNSIGNED NOT NULL,
    creado_en               DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_documento_versiones PRIMARY KEY (id),
    CONSTRAINT uq_doc_version_numero UNIQUE (documento_id, numero_version),
    CONSTRAINT uq_doc_version_nombre_interno UNIQUE (nombre_interno),
    CONSTRAINT uq_doc_version_ruta_relativa UNIQUE (ruta_relativa),
    CONSTRAINT uq_doc_version_id_doc UNIQUE (id, documento_id),
    CONSTRAINT fk_doc_version_documento FOREIGN KEY (documento_id)
        REFERENCES documentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_doc_version_subido_por FOREIGN KEY (subido_por)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_doc_version_num CHECK (numero_version >= 1),
    CONSTRAINT chk_doc_version_tamano CHECK (tamano_bytes > 0),
    CONSTRAINT chk_doc_version_sha256 CHECK (CHAR_LENGTH(sha256) = 64),
    CONSTRAINT chk_doc_version_es_actual CHECK (es_actual IN (0, 1)),
    KEY idx_doc_version_sha256 (sha256),
    KEY idx_doc_version_actual (documento_id, es_actual),
    KEY idx_doc_version_antivirus (estado_antivirus),
    KEY idx_doc_version_subido_por (subido_por)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 8. ETIQUETAS
-- Etiquetas transversales para clasificación flexible.
-- ============================================================================
CREATE TABLE IF NOT EXISTS etiquetas (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre          VARCHAR(60)     NOT NULL,
    color_hex       CHAR(7)         NOT NULL DEFAULT '#1E3A5F',
    activo          TINYINT(1)      NOT NULL DEFAULT 1,
    creado_en       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_etiquetas PRIMARY KEY (id),
    CONSTRAINT uq_etiquetas_nombre UNIQUE (nombre),
    CONSTRAINT chk_etiquetas_color CHECK (color_hex REGEXP '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT chk_etiquetas_activo CHECK (activo IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 9. DOCUMENTO_ETIQUETAS
-- Relación N:M entre documentos y etiquetas.
-- ============================================================================
CREATE TABLE IF NOT EXISTS documento_etiquetas (
    documento_id    BIGINT UNSIGNED NOT NULL,
    etiqueta_id     BIGINT UNSIGNED NOT NULL,
    asignado_en     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_documento_etiquetas PRIMARY KEY (documento_id, etiqueta_id),
    CONSTRAINT fk_de_documento FOREIGN KEY (documento_id)
        REFERENCES documentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_de_etiqueta FOREIGN KEY (etiqueta_id)
        REFERENCES etiquetas (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    KEY idx_doc_etiquetas_etiqueta (etiqueta_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 10. OCR_RESULTADOS
-- Resultado OCR ligado estrictamente 1:1 a una versión específica del documento.
-- La FK compuesta (version_id, documento_id) garantiza coherencia entre ambos.
-- ============================================================================
CREATE TABLE IF NOT EXISTS ocr_resultados (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    documento_id            BIGINT UNSIGNED NOT NULL,
    version_id              BIGINT UNSIGNED NOT NULL,
    estado                  ENUM('PENDIENTE', 'PROCESANDO', 'COMPLETADO', 'ERROR')
                                            NOT NULL DEFAULT 'PENDIENTE',
    metodo_extraccion       ENUM('NINGUNO', 'TEXTO_NATIVO', 'OCR_TESSERACT', 'MIXTO')
                                            NOT NULL DEFAULT 'NINGUNO',
    texto_extraido          LONGTEXT        NULL,
    texto_corregido         LONGTEXT        NULL,
    idioma                  VARCHAR(20)     NOT NULL DEFAULT 'spa',
    paginas_procesadas      INT UNSIGNED    NOT NULL DEFAULT 0,
    confianza_promedio      DECIMAL(5,2)    NULL,
    mensaje_error           TEXT            NULL,
    intentos                INT UNSIGNED    NOT NULL DEFAULT 0,
    revisado_manualmente    TINYINT(1)      NOT NULL DEFAULT 0,
    revisado_por            BIGINT UNSIGNED NULL,
    revisado_en             DATETIME        NULL,
    iniciado_en             DATETIME        NULL,
    completado_en           DATETIME        NULL,
    creado_en               DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_ocr_resultados PRIMARY KEY (id),
    CONSTRAINT uq_ocr_version UNIQUE (version_id),
    CONSTRAINT fk_ocr_version_documento FOREIGN KEY (version_id, documento_id)
        REFERENCES documento_versiones (id, documento_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_ocr_revisado_por FOREIGN KEY (revisado_por)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_ocr_confianza CHECK (confianza_promedio IS NULL OR (confianza_promedio >= 0.00 AND confianza_promedio <= 100.00)),
    CONSTRAINT chk_ocr_revisado CHECK (revisado_manualmente IN (0, 1)),
    KEY idx_ocr_documento (documento_id),
    KEY idx_ocr_estado (estado),
    FULLTEXT KEY ft_ocr_texto_extraido (texto_extraido),
    FULLTEXT KEY ft_ocr_texto_corregido (texto_corregido)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 11. DOCUMENTO_PERMISOS
-- Permisos explícitos para documentos CONFIDENCIALES o RESTRINGIDOS.
-- El destinatario debe ser EXCLUSIVAMENTE un usuario o un departamento (XOR).
-- ============================================================================
CREATE TABLE IF NOT EXISTS documento_permisos (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    documento_id    BIGINT UNSIGNED NOT NULL,
    usuario_id      BIGINT UNSIGNED NULL,
    departamento_id BIGINT UNSIGNED NULL,
    puede_ver       TINYINT(1)      NOT NULL DEFAULT 1,
    puede_descargar TINYINT(1)      NOT NULL DEFAULT 1,
    puede_editar    TINYINT(1)      NOT NULL DEFAULT 0,
    motivo          VARCHAR(255)    NULL,
    otorgado_por    BIGINT UNSIGNED NOT NULL,
    expira_en       DATETIME        NULL,
    activo          TINYINT(1)      NOT NULL DEFAULT 1,
    creado_en       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_documento_permisos PRIMARY KEY (id),
    CONSTRAINT uq_permiso_doc_usuario UNIQUE (documento_id, usuario_id),
    CONSTRAINT uq_permiso_doc_depto UNIQUE (documento_id, departamento_id),
    CONSTRAINT fk_permisos_documento FOREIGN KEY (documento_id)
        REFERENCES documentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_permisos_usuario FOREIGN KEY (usuario_id)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_permisos_departamento FOREIGN KEY (departamento_id)
        REFERENCES departamentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_permisos_otorgado_por FOREIGN KEY (otorgado_por)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_permisos_destinatario_xor CHECK (
        (usuario_id IS NOT NULL AND departamento_id IS NULL) OR
        (usuario_id IS NULL AND departamento_id IS NOT NULL)
    ),
    CONSTRAINT chk_permisos_ver CHECK (puede_ver IN (0, 1)),
    CONSTRAINT chk_permisos_descargar CHECK (puede_descargar IN (0, 1)),
    CONSTRAINT chk_permisos_editar CHECK (puede_editar IN (0, 1)),
    CONSTRAINT chk_permisos_activo CHECK (activo IN (0, 1)),
    CONSTRAINT chk_permisos_al_menos_uno CHECK (puede_ver = 1 OR puede_descargar = 1 OR puede_editar = 1),
    KEY idx_permisos_usuario (usuario_id, activo),
    KEY idx_permisos_departamento (departamento_id, activo),
    KEY idx_permisos_expira (expira_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 12. AUDITORIA
-- Bitácora inmutable de operaciones de seguridad y gestión documental.
-- ============================================================================
CREATE TABLE IF NOT EXISTS auditoria (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    usuario_id          BIGINT UNSIGNED NULL,
    username_intento    VARCHAR(60)     NULL,
    documento_id        BIGINT UNSIGNED NULL,
    accion              VARCHAR(60)     NOT NULL,
    entidad_afectada    VARCHAR(60)     NOT NULL,
    entidad_id          BIGINT UNSIGNED NULL,
    ip_origen           VARCHAR(45)     NULL,
    user_agent          VARCHAR(255)    NULL,
    detalles            LONGTEXT        NULL,
    fecha_evento        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_auditoria PRIMARY KEY (id),
    CONSTRAINT fk_auditoria_usuario FOREIGN KEY (usuario_id)
        REFERENCES usuarios (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_auditoria_documento FOREIGN KEY (documento_id)
        REFERENCES documentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_auditoria_detalles_json CHECK (detalles IS NULL OR JSON_VALID(detalles)),
    KEY idx_auditoria_fecha (fecha_evento),
    KEY idx_auditoria_usuario_fecha (usuario_id, fecha_evento),
    KEY idx_auditoria_doc_fecha (documento_id, fecha_evento),
    KEY idx_auditoria_accion_fecha (accion, fecha_evento)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 13. SECUENCIAS_CODIGO
-- Correlativos por departamento y año para generación segura ante concurrencia
-- mediante bloqueo pesimista (SELECT ... FOR UPDATE).
-- ============================================================================
CREATE TABLE IF NOT EXISTS secuencias_codigo (
    id                  BIGINT UNSIGNED   NOT NULL AUTO_INCREMENT,
    departamento_id     BIGINT UNSIGNED   NOT NULL,
    anio                SMALLINT UNSIGNED NOT NULL,
    ultimo_correlativo  INT UNSIGNED      NOT NULL DEFAULT 0,
    actualizado_en      DATETIME          NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_secuencias_codigo PRIMARY KEY (id),
    CONSTRAINT uq_secuencia_depto_anio UNIQUE (departamento_id, anio),
    CONSTRAINT fk_secuencias_departamento FOREIGN KEY (departamento_id)
        REFERENCES departamentos (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_secuencias_anio CHECK (anio BETWEEN 2000 AND 2100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- 14. OCR_ANALISIS_PRELIMINARES
-- Persistencia en MariaDB de escaneos preliminares OCR por usuario y SHA-256
-- para sobrevivir reinicios del backend sin caché en memoria RAM.
-- ============================================================================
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

-- ============================================================================
-- TRIGGERS DE INMUTABILIDAD (AUDITORÍA Y VERSIONES DOCUMENTALES)
-- ============================================================================
DROP TRIGGER IF EXISTS trg_auditoria_no_update;
DROP TRIGGER IF EXISTS trg_auditoria_no_delete;
DROP TRIGGER IF EXISTS trg_doc_versiones_inmutable_update;
DROP TRIGGER IF EXISTS trg_doc_versiones_no_delete;

DELIMITER $$

CREATE TRIGGER trg_auditoria_no_update
BEFORE UPDATE ON auditoria
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Los registros de auditoria son inmutables y no pueden modificarse.';
END$$

CREATE TRIGGER trg_auditoria_no_delete
BEFORE DELETE ON auditoria
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Los registros de auditoria son inmutables y no pueden eliminarse.';
END$$

CREATE TRIGGER trg_doc_versiones_inmutable_update
BEFORE UPDATE ON documento_versiones
FOR EACH ROW
BEGIN
    IF NOT (NEW.id <=> OLD.id)
       OR NOT (NEW.documento_id <=> OLD.documento_id)
       OR NOT (NEW.numero_version <=> OLD.numero_version)
       OR NOT (NEW.nombre_original <=> OLD.nombre_original)
       OR NOT (NEW.nombre_interno <=> OLD.nombre_interno)
       OR NOT (NEW.ruta_relativa <=> OLD.ruta_relativa)
       OR NOT (NEW.tipo_mime <=> OLD.tipo_mime)
       OR NOT (NEW.extension <=> OLD.extension)
       OR NOT (NEW.tamano_bytes <=> OLD.tamano_bytes)
       OR NOT (NEW.sha256 <=> OLD.sha256)
       OR NOT (NEW.subido_por <=> OLD.subido_por)
       OR NOT (NEW.creado_en <=> OLD.creado_en) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Los metadatos de archivo de una version documental son inmutables.';
    END IF;
END$$

CREATE TRIGGER trg_doc_versiones_no_delete
BEFORE DELETE ON documento_versiones
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Las versiones documentales no pueden eliminarse fisicamente.';
END$$

DELIMITER ;
