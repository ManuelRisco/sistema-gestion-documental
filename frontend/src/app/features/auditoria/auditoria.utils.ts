import { AuditAction, AuditoriaResponse } from '../../core/models';
import { StatusBadgeVariant } from '../../shared';

export interface AuditActionMeta {
  label: string;
  variant: StatusBadgeVariant;
}

export interface AuditDetailItem {
  key: string;
  label: string;
  value: string;
}

export const AUDIT_ACTION_META: Record<AuditAction, AuditActionMeta> = {
  LOGIN_EXITOSO: { label: 'Inicio de sesión', variant: 'success' },
  LOGIN_FALLIDO: { label: 'Inicio fallido', variant: 'warning' },
  LOGIN_BLOQUEADO_RATE_LIMIT: { label: 'Bloqueo por intentos', variant: 'error' },
  LOGOUT: { label: 'Cierre de sesión', variant: 'neutral' },
  CAMBIO_PASSWORD: { label: 'Cambio de contraseña', variant: 'info' },
  VISUALIZACION_DOCUMENTO: { label: 'Visualización de documento', variant: 'info' },
  DESCARGA_DOCUMENTO: { label: 'Descarga de documento', variant: 'info' },
  CONSULTA_OCR: { label: 'Consulta OCR', variant: 'info' },
  CONSULTA_VERSIONES: { label: 'Consulta de versiones', variant: 'info' },
  CREACION_DOCUMENTO: { label: 'Registro de documento', variant: 'success' },
  ACTUALIZACION_DOCUMENTO: { label: 'Actualización de documento', variant: 'info' },
  NUEVA_VERSION_DOCUMENTO: { label: 'Nueva versión documental', variant: 'info' },
  DUPLICADO_CONFIRMADO: { label: 'Duplicado confirmado', variant: 'warning' },
  ARCHIVADO_DOCUMENTO: { label: 'Documento archivado', variant: 'neutral' },
  DESARCHIVADO_DOCUMENTO: { label: 'Documento desarchivado', variant: 'success' },
  ELIMINACION_DOCUMENTO: { label: 'Eliminación de documento', variant: 'error' },
  ARCHIVO_INFECTADO_DETECTADO: { label: 'Archivo rechazado por seguridad', variant: 'error' },
  ERROR_ALMACENAMIENTO: { label: 'Error de almacenamiento', variant: 'error' },
  OCR_INICIADO: { label: 'OCR iniciado', variant: 'info' },
  OCR_COMPLETADO: { label: 'OCR completado', variant: 'success' },
  OCR_ERROR: { label: 'Error OCR', variant: 'error' },
  OCR_REINTENTO: { label: 'Reintento OCR', variant: 'warning' },
  OCR_CORRECCION_MANUAL: { label: 'Corrección OCR', variant: 'info' },
  ANALISIS_PRELIMINAR_DOCUMENTO: { label: 'Análisis preliminar OCR', variant: 'info' },
  ACCESO_DENEGADO: { label: 'Acceso denegado', variant: 'error' },
  ACCESO_BLOQUEADO_CAMBIO_PASSWORD: { label: 'Acceso bloqueado por contraseña', variant: 'warning' },
  PERMISO_OTORGADO: { label: 'Permiso otorgado', variant: 'success' },
  PERMISO_REVOCADO: { label: 'Permiso revocado', variant: 'warning' },
  USUARIO_CREADO: { label: 'Usuario creado', variant: 'success' },
  USUARIO_ACTUALIZADO: { label: 'Usuario actualizado', variant: 'info' },
  USUARIO_ROLES_MODIFICADOS: { label: 'Roles modificados', variant: 'warning' },
  USUARIO_ACTIVADO: { label: 'Usuario activado', variant: 'success' },
  USUARIO_DESACTIVADO: { label: 'Usuario desactivado', variant: 'warning' },
  USUARIO_ELIMINADO: { label: 'Usuario eliminado', variant: 'error' },
};

export const AUDIT_ACTION_OPTIONS: readonly { value: AuditAction; label: string }[] = (
  Object.entries(AUDIT_ACTION_META) as [AuditAction, AuditActionMeta][]
)
  .map(([value, meta]) => ({ value, label: meta.label }))
  .sort((a, b) => a.label.localeCompare(b.label, 'es'));

const SENSITIVE_DETAIL_FRAGMENTS = [
  'password',
  'clave',
  'token',
  'csrf',
  'xsrf',
  'jsessionid',
  'session',
  'textoextraido',
  'contenido',
  'secret',
];

const DETAIL_KEY_LABELS: Record<string, string> = {
  motivo: 'Motivo',
  tipo: 'Tipo',
  codigo: 'Código',
  documentoCodigo: 'Documento',
  numeroVersion: 'Versión',
  operacion: 'Operación',
  nivelConfidencialidad: 'Confidencialidad',
  destinatarioTipo: 'Destinatario',
  destinatarioId: 'ID destinatario',
  estado: 'Estado',
  detalle: 'Detalle',
  metodoExtraccion: 'Método OCR',
  paginasProcesadas: 'Páginas',
  roles: 'Roles',
  rolesAnteriores: 'Roles anteriores',
  rolesNuevos: 'Roles nuevos',
  username: 'Usuario',
  cambioObligatorioCompletado: 'Cambio obligatorio',
  sha256: 'SHA-256',
  nombreOriginal: 'Archivo',
  origen: 'Origen',
  ruta: 'Ruta',
};

export function formatAuditAction(accion: string): AuditActionMeta {
  if (accion in AUDIT_ACTION_META) {
    return AUDIT_ACTION_META[accion as AuditAction];
  }
  return { label: accion, variant: 'neutral' };
}

function isSensitiveKey(key: string): boolean {
  const lower = key.toLowerCase();
  return SENSITIVE_DETAIL_FRAGMENTS.some((fragment) => lower.includes(fragment));
}

function formatDetailValue(key: string, value: unknown): string {
  if (typeof value === 'boolean') {
    return value ? 'Sí' : 'No';
  }
  if (Array.isArray(value)) {
    return value.map((item) => String(item)).join(', ');
  }
  const text = String(value);
  if (key === 'sha256' && text.length > 16) {
    return `${text.slice(0, 12)}...`;
  }
  return text;
}

export function parseAuditoriaDetalles(raw: string | null): AuditDetailItem[] {
  if (!raw || !raw.trim()) {
    return [];
  }

  try {
    const parsed = JSON.parse(raw) as unknown;
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return [];
    }

    const items: AuditDetailItem[] = [];
    for (const [key, value] of Object.entries(parsed)) {
      if (value === null || value === undefined || isSensitiveKey(key)) {
        continue;
      }
      const formatted = formatDetailValue(key, value);
      if (!formatted) {
        continue;
      }
      items.push({
        key,
        label: DETAIL_KEY_LABELS[key] ?? key,
        value: formatted,
      });
    }
    return items;
  } catch {
    return [];
  }
}

export function summarizeAuditoriaDetalles(row: AuditoriaResponse): string {
  const details = parseAuditoriaDetalles(row.detalles);
  if (details.length > 0) {
    return details
      .slice(0, 2)
      .map((item) => `${item.label}: ${item.value}`)
      .join(' · ');
  }
  if (row.entidadAfectada) {
    return row.entidadId !== null
      ? `${row.entidadAfectada} #${row.entidadId}`
      : row.entidadAfectada;
  }
  return '-';
}
