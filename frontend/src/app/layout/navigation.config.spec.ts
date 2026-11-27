import { NAV_ITEMS, filterNavigationItems } from './navigation.config';

describe('navigation.config', () => {
  it('debería incluir las 10 opciones obligatorias del sistema', () => {
    const labels = NAV_ITEMS.map((item) => item.label);
    expect(labels).toEqual([
      'Dashboard',
      'Documentos',
      'Registrar documento',
      'Búsqueda avanzada',
      'OCR',
      'Usuarios',
      'Departamentos',
      'Categorías',
      'Auditoría',
      'Perfil',
    ]);
  });

  it('debería devolver todas las opciones cuando no hay sesión conectada (null)', () => {
    const result = filterNavigationItems(NAV_ITEMS, null, null);
    expect(result.length).toBe(10);
  });

  it('debería filtrar administración y OCR según rol y permiso de carga', () => {
    const empleadoSinCarga = filterNavigationItems(NAV_ITEMS, ['EMPLEADO'], false);
    expect(empleadoSinCarga.map((i) => i.id)).toEqual([
      'dashboard',
      'documentos',
      'busqueda',
      'perfil',
    ]);

    const responsableConCarga = filterNavigationItems(NAV_ITEMS, ['RESPONSABLE_AREA'], true);
    expect(responsableConCarga.map((i) => i.id)).toEqual([
      'dashboard',
      'documentos',
      'registrar-documento',
      'busqueda',
      'ocr',
      'perfil',
    ]);

    const adminConCarga = filterNavigationItems(NAV_ITEMS, ['ADMIN_TI'], true);
    expect(adminConCarga.length).toBe(10);
  });
});
