import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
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
import { AuthUserResponse, DepartamentoResponse, UsuarioResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { NotificationService } from '../../core/services/notification.service';
import {
  UsuarioFormDialogComponent,
  UsuarioFormDialogData,
} from './components/usuario-form-dialog/usuario-form-dialog.component';
import { UsuariosComponent } from './usuarios.component';

registerLocaleData(localeEsPe);

const ADMIN_AUTH: AuthUserResponse = {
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

const RESP_AUTH: AuthUserResponse = {
  ...ADMIN_AUTH,
  id: 2,
  username: 'resp.contabilidad',
  roles: ['RESPONSABLE_AREA'],
};

const DEPARTAMENTOS: DepartamentoResponse[] = [
  {
    id: 1,
    codigo: 'SIS',
    nombre: 'Sistemas',
    descripcion: null,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
  {
    id: 2,
    codigo: 'CONT',
    nombre: 'Contabilidad',
    descripcion: null,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

const USUARIOS_LIST: UsuarioResponse[] = [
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
    departamentoId: 2,
    departamentoCodigo: 'CONT',
    departamentoNombre: 'Contabilidad',
    roles: ['EMPLEADO'],
    puedeSubirDocumentos: false,
    activo: true,
    requiereCambioPassword: false,
    ultimoAcceso: null,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

async function resolveGuardResult(result: MaybeAsync<GuardResult>): Promise<GuardResult> {
  if (isObservable(result)) {
    return firstValueFrom(result);
  }
  return result;
}

describe('UsuariosComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let dialogOpenSpy: ReturnType<typeof vi.fn>;
  let notificationSpy: {
    success: ReturnType<typeof vi.fn>;
    warning: ReturnType<typeof vi.fn>;
    error: ReturnType<typeof vi.fn>;
    info: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    dialogOpenSpy = vi.fn().mockReturnValue({ afterClosed: () => of(true) });
    notificationSpy = {
      success: vi.fn(),
      warning: vi.fn(),
      error: vi.fn(),
      info: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [UsuariosComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'es-PE' },
        { provide: NotificationService, useValue: notificationSpy },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: dialogOpenSpy } })
      .compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
    authService.setAuthenticatedUser(ADMIN_AUTH);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería listar usuarios, filtrar por departamento y confirmar antes de desactivar otro usuario', () => {
    const fixture = TestBed.createComponent(UsuariosComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/departamentos?soloActivos=false').flush(DEPARTAMENTOS);
    httpMock.expectOne('/api/usuarios?page=0&size=20&sort=username,asc').flush({
      content: USUARIOS_LIST,
      page: 0,
      size: 20,
      totalElements: 2,
      totalPages: 1,
      first: true,
      last: true,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Carlos Mendoza');
    expect(el.textContent).toContain('emp.ventas');
    expect(el.textContent).toContain('Administrador TI');

    // No puede desactivarse a sí mismo
    const comp = fixture.componentInstance;
    comp['toggleEstado'](USUARIOS_LIST[0]);
    httpMock.expectNone('/api/usuarios/1/estado');

    // Desactivar otro usuario abre confirmación y ejecuta PATCH /estado
    comp['toggleEstado'](USUARIOS_LIST[1]);
    expect(dialogOpenSpy).toHaveBeenCalled();
    expect(dialogOpenSpy.mock.calls[0][1].data.title).toBe('Desactivar usuario');

    const patchReq = httpMock.expectOne('/api/usuarios/3/estado');
    expect(patchReq.request.method).toBe('PATCH');
    expect(patchReq.request.body).toEqual({ activo: false });
    patchReq.flush({ ...USUARIOS_LIST[1], activo: false });
    fixture.detectChanges();

    expect(notificationSpy.success).toHaveBeenCalledWith('Usuario desactivado');

    // Filtrar por departamento consulta backend
    comp['filterForm'].controls.departamentoId.setValue(2);
    comp['onDepartamentoChange']();
    const deptReq = httpMock.expectOne(
      '/api/usuarios?departamentoId=2&page=0&size=20&sort=username,asc',
    );
    deptReq.flush({
      content: [USUARIOS_LIST[1]],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
  });

  it('debería manejar error HTTP y restringir ruta /usuarios solo a ADMIN_TI', async () => {
    const fixture = TestBed.createComponent(UsuariosComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/departamentos?soloActivos=false').flush([]);
    httpMock
      .expectOne('/api/usuarios?page=0&size=20&sort=username,asc')
      .flush({ message: 'Prohibido' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain(
      'Sin autorización para administrar usuarios.',
    );

    const router = TestBed.inject(Router);
    authService.setAuthenticatedUser(RESP_AUTH);
    const mainRoute = routes.find((r) => r.path === '');
    const usuariosRoute = mainRoute?.children?.find((r) => r.path === 'usuarios');
    const guard = usuariosRoute!.canActivate![0] as CanActivateFn;

    const result = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/usuarios' } as RouterStateSnapshot),
      ),
    );
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/dashboard');
  });
});

describe('UsuarioFormDialogComponent', () => {
  it('debería validar formulario de creación, asignar múltiples roles y enviar POST', async () => {
    const dialogCloseSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [UsuarioFormDialogComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: { close: dialogCloseSpy } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            mode: 'create',
            departamentos: DEPARTAMENTOS,
            isSelf: false,
          } satisfies UsuarioFormDialogData,
        },
        {
          provide: NotificationService,
          useValue: { success: vi.fn(), warning: vi.fn(), error: vi.fn(), info: vi.fn() },
        },
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UsuarioFormDialogComponent);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['form'].patchValue({
      nombres: 'Ana',
      apellidos: 'Vega',
      username: 'ana.vega',
      email: 'ana@tecnofilm.com.pe',
      password: 'debil',
      departamentoId: 2,
      roles: ['RESPONSABLE_AREA', 'EMPLEADO'],
      puedeSubirDocumentos: true,
    });
    expect(comp['form'].controls.password.invalid).toBe(true);

    comp['form'].controls.password.setValue('ClaveFuerte#2026');
    comp['guardar']();

    const postReq = httpMock.expectOne('/api/usuarios');
    expect(postReq.request.method).toBe('POST');
    expect(postReq.request.body.roles).toEqual(['RESPONSABLE_AREA', 'EMPLEADO']);
    postReq.flush({ ...USUARIOS_LIST[1], id: 9, username: 'ana.vega' });
    expect(dialogCloseSpy).toHaveBeenCalled();
    httpMock.verify();
  });

  it('debería proteger los roles propios en modo edición', async () => {
    const dialogCloseSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [UsuarioFormDialogComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: { close: dialogCloseSpy } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: {
            mode: 'edit',
            usuario: USUARIOS_LIST[0],
            departamentos: DEPARTAMENTOS,
            isSelf: true,
          } satisfies UsuarioFormDialogData,
        },
        {
          provide: NotificationService,
          useValue: { success: vi.fn(), warning: vi.fn(), error: vi.fn(), info: vi.fn() },
        },
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UsuarioFormDialogComponent);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp['form'].controls.roles.disabled).toBe(true);
    comp['guardar']();

    const putReq = httpMock.expectOne('/api/usuarios/1');
    expect(putReq.request.method).toBe('PUT');
    expect(putReq.request.body.roles).toEqual(['ADMIN_TI']);
    putReq.flush(USUARIOS_LIST[0]);
    expect(dialogCloseSpy).toHaveBeenCalled();
    httpMock.verify();
  });
});
