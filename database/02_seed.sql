-- ============================================================================
-- TECNOFILM S.A.C. - Sistema Integral de Gestión Documental
-- Archivo: database/02_seed.sql
-- Descripción: Datos iniciales ficticios e idempotentes para puesta en marcha.
--              Las contraseñas utilizan hashes BCrypt (coste 10) reales.
-- IMPORTANTE: Cambiar las contraseñas de prueba antes de pasar a producción.
-- ============================================================================

SET NAMES utf8mb4;
USE tecnofilm_gestion_documental;

-- ============================================================================
-- 1. DEPARTAMENTOS INICIALES
-- ============================================================================
INSERT IGNORE INTO departamentos (codigo, nombre, descripcion, activo) VALUES
    ('SIS',  'Sistemas',          'Tecnología de la información, infraestructura, soporte y digitalización histórica', 1),
    ('CONT', 'Contabilidad',      'Gestión contable, tributaria, facturación y comprobantes financieros', 1),
    ('ADM',  'Administración',    'Gestión administrativa general, contratos corporativos y servicios', 1),
    ('RRHH', 'Recursos Humanos',  'Administración de personal, legajos, planillas y bienestar laboral', 1),
    ('VEN',  'Ventas',            'Gestión comercial, cotizaciones, clientes y órdenes de venta', 1),
    ('ING',  'Ingeniería',        'Planos técnicos, fichas técnicas, especificaciones y proyectos', 1),
    ('OPE',  'Operaciones',       'Procesos productivos, control de planta, guías y logística operativa', 1);

-- ============================================================================
-- 2. ROLES DEL SISTEMA
-- Nota: ADMIN_TI administra la plataforma, pero NO tiene acceso irrestricto
--       automático al contenido de documentos CONFIDENCIAL o RESTRINGIDO.
-- ============================================================================
INSERT IGNORE INTO roles (nombre, descripcion) VALUES
    ('ADMIN_TI',         'Administrador de plataforma: gestiona usuarios, departamentos, categorías, auditoría y operación técnica sin acceso irrestricto automático a documentos confidenciales o restringidos.'),
    ('RESPONSABLE_AREA', 'Responsable documental de área: gestiona, clasifica, edita metadatos y aprueba documentos de su departamento.'),
    ('EMPLEADO',         'Usuario operativo: consulta, descarga documentos autorizados y registra nuevos documentos según permisos.');

-- ============================================================================
-- 3. CATEGORÍAS DOCUMENTALES INICIALES
-- ============================================================================
INSERT IGNORE INTO categorias_documento (codigo, nombre, descripcion, requiere_ocr_por_defecto, activo) VALUES
    ('FACT', 'Facturas y Comprobantes',       'Facturas, boletas, notas de crédito, notas de débito y comprobantes de pago', 1, 1),
    ('CONT', 'Contratos y Convenios',         'Contratos comerciales, laborales, adendas y convenios interinstitucionales', 1, 1),
    ('MEMO', 'Memorandos y Oficios',          'Comunicaciones internas, memorandos, circulares y oficios formales', 1, 1),
    ('PLAN', 'Planos e Ingeniería',           'Planos constructivos, diagramas técnicos y especificaciones de ingeniería', 1, 1),
    ('LEGA', 'Legajos de Personal',           'Expedientes laborales, certificados, evaluaciones y constancias', 1, 1),
    ('ORDC', 'Órdenes de Compra y Servicio',  'Órdenes de compra, órdenes de servicio y cotizaciones aprobadas', 1, 1),
    ('INFT', 'Informes Técnicos y Operativos','Reportes de mantenimiento, calidad, producción e incidencias', 1, 1),
    ('POLP', 'Políticas y Procedimientos',    'Manuales internos, instructivos, reglamentos y procedimientos ISO', 1, 1),
    ('ACTA', 'Actas y Resoluciones',          'Actas de directorio, comités y resoluciones administrativas', 1, 1);

-- ============================================================================
-- 4. ETIQUETAS INICIALES
-- ============================================================================
INSERT IGNORE INTO etiquetas (nombre, color_hex, activo) VALUES
    ('Urgente',    '#C62828', 1),
    ('Legal',      '#4A148C', 1),
    ('Tributario', '#1565C0', 1),
    ('Histórico',  '#5D4037', 1),
    ('ISO',        '#00695C', 1),
    ('Vigente',    '#2E7D32', 1);

-- ============================================================================
-- 5. USUARIOS FICTICIOS DE PRUEBA (BCrypt strength=10)
-- Credenciales de prueba:
--   admin.ti           -> AdminTI#2026!
--   resp.contabilidad  -> RespCont#2026!
--   emp.ventas         -> EmpVent#2026!
-- ============================================================================
INSERT IGNORE INTO usuarios (
    username, email, password_hash, nombres, apellidos,
    departamento_id, puede_subir_documentos, activo, requiere_cambio_password
)
SELECT
    'admin.ti',
    'admin.ti@tecnofilm.local',
    '$2a$10$GjSUuXq.gumDRbShCoffneYx2JxjLFkbhmUtxuPZ0v8mCGuK6.Wlm',
    'Carlos Eduardo',
    'Mendoza Quispe',
    d.id,
    1,
    1,
    1
FROM departamentos d
WHERE d.codigo = 'SIS';

INSERT IGNORE INTO usuarios (
    username, email, password_hash, nombres, apellidos,
    departamento_id, puede_subir_documentos, activo, requiere_cambio_password
)
SELECT
    'resp.contabilidad',
    'resp.contabilidad@tecnofilm.local',
    '$2a$10$ySLQ5ncWthEdcyczIkVg7eD8Rrx0ZNvdPaxl/mb7wfhI0Lv0uEKZW',
    'María Elena',
    'Rojas Paredes',
    d.id,
    1,
    1,
    1
FROM departamentos d
WHERE d.codigo = 'CONT';

INSERT IGNORE INTO usuarios (
    username, email, password_hash, nombres, apellidos,
    departamento_id, puede_subir_documentos, activo, requiere_cambio_password
)
SELECT
    'emp.ventas',
    'emp.ventas@tecnofilm.local',
    '$2a$10$xRsvq9CsUuA4Su17YBa/QuChfD5J6gtJogunlZKSsyQFArkUBk/p.',
    'Luis Alberto',
    'Salazar Torres',
    d.id,
    1,
    1,
    1
FROM departamentos d
WHERE d.codigo = 'VEN';

-- ============================================================================
-- 6. ASIGNACIÓN DE ROLES A USUARIOS INICIALES
-- ============================================================================
INSERT IGNORE INTO usuarios_roles (usuario_id, rol_id)
SELECT u.id, r.id
FROM usuarios u
JOIN roles r ON r.nombre = 'ADMIN_TI'
WHERE u.username = 'admin.ti';

INSERT IGNORE INTO usuarios_roles (usuario_id, rol_id)
SELECT u.id, r.id
FROM usuarios u
JOIN roles r ON r.nombre = 'RESPONSABLE_AREA'
WHERE u.username = 'resp.contabilidad';

INSERT IGNORE INTO usuarios_roles (usuario_id, rol_id)
SELECT u.id, r.id
FROM usuarios u
JOIN roles r ON r.nombre = 'EMPLEADO'
WHERE u.username = 'emp.ventas';

-- ============================================================================
-- 7. SECUENCIAS DE CÓDIGOS DOCUMENTALES PARA EL AÑO 2026
-- ============================================================================
INSERT IGNORE INTO secuencias_codigo (departamento_id, anio, ultimo_correlativo)
SELECT d.id, 2026, 0
FROM departamentos d;

-- ============================================================================
-- 8. EVENTO INICIAL DE AUDITORÍA (IDEMPOTENTE)
-- ============================================================================
INSERT INTO auditoria (
    usuario_id, username_intento, documento_id, accion,
    entidad_afectada, entidad_id, ip_origen, user_agent, detalles
)
SELECT
    u.id,
    u.username,
    NULL,
    'SISTEMA_INICIALIZADO',
    'SISTEMA',
    NULL,
    '127.0.0.1',
    'MariaDB-Seed-Script',
    '{"evento":"Carga inicial de esquema y datos semilla de Tecnofilm"}'
FROM usuarios u
WHERE u.username = 'admin.ti'
  AND NOT EXISTS (
      SELECT 1 FROM auditoria a WHERE a.accion = 'SISTEMA_INICIALIZADO'
  );
