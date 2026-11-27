import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog } from '@angular/material/dialog';
import {
  ActivatedRouteSnapshot,
  CanActivateFn,
  GuardResult,
  MaybeAsync,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { firstValueFrom, isObservable, of } from 'rxjs';
import { vi } from 'vitest';
import { routes } from '../../app.routes';
import { AuthUserResponse, AuditoriaResponse, UsuarioResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { AuditoriaComponent } from './auditoria.component';
import { AuditoriaDetalleDialogComponent } from './components/auditoria-detalle-dialog/auditoria-detalle-dialog.component';

registerLocaleData(localeEsPe);

const USUARIOS_MOCK: UsuarioResponse[] = [
  {
    id: 1,
    username: 'admin.ti',
    email: 'admin.ti@tecnofilm.com.pe',
    nombres: 'Carlos',
    apellidos: 'Mendoza',
    departamentoId: 1,
    departamentoCodigo: 'SIS',
    departamentoNombre: 'Sistemas',
    roles: ['ADMIN_TI'],
    puedeSubirDocumentos: true,
    activo: true,
    requiereCambioPassword: false,
    ultimoAcceso: null,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
  {
    id: 3,
    username: 'emp.ventas',
    email: 'ventas@tecnofilm.com.pe',
    nombres: 'Lucía',
    apellidos: 'Rojas',
    departamentoId: 3,
    departamentoCodigo: 'VEN',
    departamentoNombre: 'Ventas',
    roles: ['EMPLEADO'],
    puedeSubirDocumentos: true,
    activo: true,
    requiereCambioPassword: false,
    ultimoAcceso: null,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

const EVENTOS_MOCK: AuditoriaResponse[] = [
  {
    id: 101,
    usuarioId: 3,
    username: 'emp.ventas',
    usernameIntento: 'emp.ventas',
    documentoId: 50,
    documentoCodigo: 'DOC-VEN-2026-00012',
    accion: 'DESCARGA_DOCUMENTO',
    entidadAfectada: 'DOCUMENTO_VERSION',
    entidadId: 77,
    ipOrigen: '10.0.1.25',
    userAgent: 'Mozilla/5.0',
    detalles: '{"codigo":"DOC-VEN-2026-00012","numeroVersion":2,"token":"noMostrar"}',
    fechaEvento: '2026-11-26T14:15:30',
  },
  {
    id: 100,
    usuarioId: null,
    username: null,
    usernameIntento: 'usuario.externo',
    documentoId: null,
    documentoCodigo: null,
    accion: 'LOGIN_FALLIDO',
    entidadAfectada: 'AUTH',
    entidadId: null,
    ipOrigen: '192.168.1.40',
    userAgent: 'Mozilla/5.0',
    detalles: '{"motivo":"BadCredentialsException","password":"oculto"}',
    fechaEvento: '2026-11-26T14:10:00',
  },
];

const ADMIN_USER: AuthUserResponse = {
  id: 1,
  username: 'admin.ti',
  email: 'admin.ti@tecnofilm.com.pe',
  nombres: 'Carlos',
  apellidos: 'Mendoza',
  departamentoId: 1,
  departamentoCodigo: 'SIS',
  departamentoNombre: 'Sistemas',
  roles: ['ADMIN_TI'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

const RESP_USER: AuthUserResponse = {
  ...ADMIN_USER,
  id: 2,
  username: 'resp.cont',
  roles: ['RESPONSABLE_AREA'],
};

const EMP_USER: AuthUserResponse = {
  ...ADMIN_USER,
  id: 3,
  username: 'emp.ventas',
  roles: ['EMPLEADO'],
};

async function resolveGuardResult(result: MaybeAsync<GuardResult>): Promise<GuardResult> {
  if (isObservable(result)) {
    return firstValueFrom(result);
  }
  return result;
}

describe('AuditoriaComponent', () => {
  let httpMock: HttpTestingController;
  let dialogOpenSpy: ReturnType<typeof vi.fn>;
  let authService: AuthService;

  beforeEach(async () => {
    dialogOpenSpy = vi.fn().mockReturnValue({ afterClosed: () => of(undefined) });

    await TestBed.configureTestingModule({
      imports: [AuditoriaComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'es-PE' },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: dialogOpenSpy } })
      .compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
    authService.setAuthenticatedUser(ADMIN_USER);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería listar eventos sin secretos, mostrar guion sin documento y abrir detalle', () => {
    const fixture = TestBed.createComponent(AuditoriaComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/usuarios?page=0&size=200&sort=nombres,asc').flush({
      content: USUARIOS_MOCK,
      page: 0,
      size: 200,
      totalElements: 2,
      totalPages: 1,
      first: true,
      last: true,
    });
    httpMock.expectOne('/api/auditoria?page=0&size=20&sort=fechaEvento,desc').flush({
      content: EVENTOS_MOCK,
      page: 0,
      size: 20,
      totalElements: 2,
      totalPages: 1,
      first: true,
      last: true,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    const text = el.textContent ?? '';
    expect(text).toContain('emp.ventas');
    expect(text).toContain('usuario.externo');
    expect(text).toContain('Descarga de documento');
    expect(text).toContain('Inicio fallido');
    expect(text).toContain('DOC-VEN-2026-00012');
    expect(text).toContain('BadCredentialsException');
    expect(text).not.toContain('noMostrar');
    expect(text).not.toContain('oculto');
    expect(text).not.toContain('Editar');
    expect(text).not.toContain('Eliminar');

    // Abrir diálogo de detalle al pulsar Ver
    const verBtn = Array.from(el.querySelectorAll('button')).find(
      (b) => b.textContent?.trim() === 'Ver',
    );
    verBtn?.click();

    expect(dialogOpenSpy).toHaveBeenCalledWith(
      AuditoriaDetalleDialogComponent,
      expect.objectContaining({
        data: EVENTOS_MOCK[0],
      }),
    );
  });

  it('debería validar rango de fechas, filtrar en backend, paginar y limpiar filtros', () => {
    const fixture = TestBed.createComponent(AuditoriaComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/usuarios?page=0&size=200&sort=nombres,asc').flush({
      content: USUARIOS_MOCK,
      page: 0,
      size: 200,
      totalElements: 2,
      totalPages: 1,
      first: true,
      last: true,
    });
    httpMock.expectOne('/api/auditoria?page=0&size=20&sort=fechaEvento,desc').flush({
      content: EVENTOS_MOCK,
      page: 0,
      size: 20,
      totalElements: 25,
      totalPages: 2,
      first: true,
      last: false,
    });
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // Rango de fechas invertido -> error local y sin request HTTP
    comp['filterForm'].setValue({
      usuarioId: 3,
      accion: 'DESCARGA_DOCUMENTO',
      fechaDesde: '2026-11-26',
      fechaHasta: '2026-11-20',
    });
    comp['buscar']();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(
      'La fecha desde no puede ser posterior a la fecha hasta.',
    );

    // Filtros válidos -> consulta backend
    comp['filterForm'].setValue({
      usuarioId: 3,
      accion: 'DESCARGA_DOCUMENTO',
      fechaDesde: '2026-11-01',
      fechaHasta: '2026-11-26',
    });
    comp['buscar']();

    const filterReq = httpMock.expectOne((r) => r.url === '/api/auditoria');
    expect(filterReq.request.params.get('usuarioId')).toBe('3');
    expect(filterReq.request.params.get('accion')).toBe('DESCARGA_DOCUMENTO');
    expect(filterReq.request.params.get('fechaDesde')).toBe('2026-11-01');
    expect(filterReq.request.params.get('fechaHasta')).toBe('2026-11-26');
    expect(filterReq.request.params.get('page')).toBe('0');
    filterReq.flush({
      content: [EVENTOS_MOCK[0]],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });

    // Paginación conserva filtros activos
    comp['onPageChange']({ pageIndex: 1, pageSize: 10, length: 25 });
    const pageReq = httpMock.expectOne((r) => r.url === '/api/auditoria');
    expect(pageReq.request.params.get('page')).toBe('1');
    expect(pageReq.request.params.get('size')).toBe('10');
    expect(pageReq.request.params.get('usuarioId')).toBe('3');
    pageReq.flush({
      content: [],
      page: 1,
      size: 10,
      totalElements: 1,
      totalPages: 1,
      first: false,
      last: true,
    });

    // Limpiar reinicia filtros y consulta página 0
    comp['limpiar']();
    const resetReq = httpMock.expectOne('/api/auditoria?page=0&size=10&sort=fechaEvento,desc');
    expect(resetReq.request.params.get('usuarioId')).toBeNull();
    expect(resetReq.request.params.get('accion')).toBeNull();
    resetReq.flush({
      content: EVENTOS_MOCK,
      page: 0,
      size: 10,
      totalElements: 2,
      totalPages: 1,
      first: true,
      last: true,
    });
  });

  it('debería manejar errores HTTP y proteger ruta /auditoria solo para ADMIN_TI', async () => {
    const fixture = TestBed.createComponent(AuditoriaComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/usuarios?page=0&size=200&sort=nombres,asc').flush(null, {
      status: 500,
      statusText: 'Server Error',
    });
    httpMock
      .expectOne('/api/auditoria?page=0&size=20&sort=fechaEvento,desc')
      .flush({ message: 'No fue posible consultar auditoría.' }, { status: 500, statusText: 'Error' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('No fue posible consultar auditoría.');

    const retryBtn = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('button'),
    ).find((b) => b.textContent?.includes('Reintentar'));
    retryBtn?.click();

    httpMock.expectOne('/api/auditoria?page=0&size=20&sort=fechaEvento,desc').flush({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Sin registros de auditoría');

    // Validación de RoleGuard en ruta /auditoria
    const router = TestBed.inject(Router);
    const mainRoute = routes.find((r) => r.path === '');
    const auditoriaRoute = mainRoute?.children?.find((r) => r.path === 'auditoria');
    const guard = auditoriaRoute!.canActivate![0] as CanActivateFn;

    authService.setAuthenticatedUser(RESP_USER);
    const respResult = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/auditoria' } as RouterStateSnapshot),
      ),
    );
    expect(respResult instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(respResult as UrlTree)).toBe('/dashboard');

    authService.setAuthenticatedUser(EMP_USER);
    const empResult = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/auditoria' } as RouterStateSnapshot),
      ),
    );
    expect(empResult instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(empResult as UrlTree)).toBe('/dashboard');

    authService.setAuthenticatedUser(ADMIN_USER);
    const adminResult = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/auditoria' } as RouterStateSnapshot),
      ),
    );
    expect(adminResult).toBe(true);
  });
});

describe('AuditoriaDetalleDialogComponent', () => {
  it('debería renderizar detalle completo del evento omitiendo claves sensibles', async () => {
    await TestBed.configureTestingModule({
      imports: [AuditoriaDetalleDialogComponent],
      providers: [
        { provide: LOCALE_ID, useValue: 'es-PE' },
        { provide: MAT_DIALOG_DATA, useValue: EVENTOS_MOCK[0] },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(AuditoriaDetalleDialogComponent);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Detalle del evento');
    expect(text).toContain('emp.ventas');
    expect(text).toContain('Descarga de documento');
    expect(text).toContain('DOC-VEN-2026-00012');
    expect(text).toContain('DOCUMENTO_VERSION #77');
    expect(text).toContain('10.0.1.25');
    expect(text).toContain('Mozilla/5.0');
    expect(text).toContain('Versión');
    expect(text).not.toContain('noMostrar');
    expect(text).not.toContain('Editar');
    expect(text).not.toContain('Eliminar');
  });
});
