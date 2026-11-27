import { RolCodigo } from '../core/models';

export type NavSection = 'principal' | 'administracion' | 'cuenta';

export interface NavItem {
  id: string;
  label: string;
  icon: string;
  route: string;
  section: NavSection;
  allowedRoles?: readonly RolCodigo[];
  requiresUploadPermission?: boolean;
  exact?: boolean;
}

export interface NavbarUserSummary {
  displayName: string;
  username: string;
  departamentoNombre: string | null;
  roles: readonly RolCodigo[];
}

export const NAV_SECTION_LABELS: Record<NavSection, string> = {
  principal: 'Principal',
  administracion: 'Administración',
  cuenta: 'Cuenta',
};

export const NAV_ITEMS: readonly NavItem[] = [
  {
    id: 'dashboard',
    label: 'Dashboard',
    icon: 'dashboard',
    route: '/dashboard',
    section: 'principal',
    exact: true,
  },
  {
    id: 'documentos',
    label: 'Documentos',
    icon: 'description',
    route: '/documentos',
    section: 'principal',
    exact: true,
  },
  {
    id: 'registrar-documento',
    label: 'Registrar documento',
    icon: 'upload_file',
    route: '/documentos/nuevo',
    section: 'principal',
    requiresUploadPermission: true,
    exact: true,
  },
  {
    id: 'busqueda',
    label: 'Búsqueda avanzada',
    icon: 'manage_search',
    route: '/busqueda',
    section: 'principal',
  },
  {
    id: 'ocr',
    label: 'OCR',
    icon: 'document_scanner',
    route: '/ocr',
    section: 'principal',
    allowedRoles: ['ADMIN_TI', 'RESPONSABLE_AREA'],
  },
  {
    id: 'usuarios',
    label: 'Usuarios',
    icon: 'group',
    route: '/usuarios',
    section: 'administracion',
    allowedRoles: ['ADMIN_TI'],
  },
  {
    id: 'departamentos',
    label: 'Departamentos',
    icon: 'apartment',
    route: '/departamentos',
    section: 'administracion',
    allowedRoles: ['ADMIN_TI'],
  },
  {
    id: 'categorias',
    label: 'Categorías',
    icon: 'category',
    route: '/categorias',
    section: 'administracion',
    allowedRoles: ['ADMIN_TI'],
  },
  {
    id: 'auditoria',
    label: 'Auditoría',
    icon: 'history',
    route: '/auditoria',
    section: 'administracion',
    allowedRoles: ['ADMIN_TI'],
  },
  {
    id: 'perfil',
    label: 'Perfil',
    icon: 'account_circle',
    route: '/perfil',
    section: 'cuenta',
  },
];

/**
 * Filtra las opciones de navegación según roles y permiso de carga.
 * Si `userRoles` es null (previo a conectar AuthService en la Sub-etapa 7.3),
 * devuelve la configuración completa para inspección estructural del layout.
 */
export function filterNavigationItems(
  items: readonly NavItem[],
  userRoles: readonly RolCodigo[] | null,
  canUpload: boolean | null,
): NavItem[] {
  if (userRoles === null) {
    return [...items];
  }

  return items.filter((item) => {
    const roleAuthorized =
      !item.allowedRoles ||
      item.allowedRoles.some((role) => userRoles.includes(role));

    const uploadAuthorized =
      !item.requiresUploadPermission || canUpload === true;

    return roleAuthorized && uploadAuthorized;
  });
}
