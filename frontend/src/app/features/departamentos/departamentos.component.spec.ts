import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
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
import { AuthUserResponse, DepartamentoResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { NotificationService } from '../../core/services/notification.service';
import {
  DepartamentoFormDialogComponent,
  DepartamentoFormDialogData,
} from './components/departamento-form-dialog/departamento-form-dialog.component';
import { DepartamentosComponent } from './departamentos.component';

const DEPTOS: DepartamentoResponse[] = [
  {
    id: 1,
    codigo: 'SIS',
    nombre: 'Sistemas',
    descripcion: 'TI',
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
  {
    id: 2,
    codigo: 'CONT',
    nombre: 'Contabilidad',
    descripcion: null,
    activo: false,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

const EMP_USER: AuthUserResponse = {
  id: 3,
  username: 'emp.ventas',
  email: 'ventas@tecnofilm.com.pe',
  nombres: 'Lucía',
  apellidos: 'Rojas',
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

async function resolveGuardResult(result: MaybeAsync<GuardResult>): Promise<GuardResult> {
  if (isObservable(result)) {
    return firstValueFrom(result);
  }
  return result;
}

describe('DepartamentosComponent', () => {
  let httpMock: HttpTestingController;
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
      imports: [DepartamentosComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: NotificationService, useValue: notificationSpy },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: dialogOpenSpy } })
      .compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería listar departamentos, filtrar por estado y confirmar al desactivar', () => {
    const fixture = TestBed.createComponent(DepartamentosComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/departamentos?soloActivos=false').flush(DEPTOS);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('SIS');
    expect(el.textContent).toContain('Sistemas');
    expect(el.textContent).toContain('Contabilidad');

    const comp = fixture.componentInstance;
    comp['filterForm'].controls.estado.setValue('INACTIVOS');
    comp['onEstadoChange']();
    fixture.detectChanges();
    expect(comp['filteredDepartamentos']().length).toBe(1);

    comp['limpiarFiltros']();
    fixture.detectChanges();

    comp['toggleEstado'](DEPTOS[0]);
    expect(dialogOpenSpy).toHaveBeenCalled();
    expect(dialogOpenSpy.mock.calls[0][1].data.title).toBe('Desactivar departamento');

    const patchReq = httpMock.expectOne('/api/departamentos/1/estado');
    expect(patchReq.request.body).toEqual({ activo: false });
    patchReq.flush({ ...DEPTOS[0], activo: false });
    expect(notificationSpy.success).toHaveBeenCalledWith('Departamento desactivado');
  });

  it('debería manejar errores HTTP y proteger /departamentos para roles no autorizados', async () => {
    const fixture = TestBed.createComponent(DepartamentosComponent);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/departamentos?soloActivos=false')
      .flush({ message: 'Error servidor' }, { status: 500, statusText: 'Error' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Error servidor');

    const authService = TestBed.inject(AuthService);
    const router = TestBed.inject(Router);
    authService.setAuthenticatedUser(EMP_USER);

    const mainRoute = routes.find((r) => r.path === '');
    const depRoute = mainRoute?.children?.find((r) => r.path === 'departamentos');
    const guard = depRoute!.canActivate![0] as CanActivateFn;

    const result = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/departamentos' } as RouterStateSnapshot),
      ),
    );
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/dashboard');
  });
});

describe('DepartamentoFormDialogComponent', () => {
  it('debería crear departamento normalizando el código a mayúsculas', async () => {
    const closeSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [DepartamentoFormDialogComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: { close: closeSpy } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { mode: 'create' } satisfies DepartamentoFormDialogData,
        },
        {
          provide: NotificationService,
          useValue: { success: vi.fn(), warning: vi.fn(), error: vi.fn(), info: vi.fn() },
        },
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DepartamentoFormDialogComponent);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['form'].patchValue({
      codigo: 'log',
      nombre: 'Logística',
      descripcion: 'Almacén',
    });
    comp['guardar']();

    const req = httpMock.expectOne('/api/departamentos');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      codigo: 'LOG',
      nombre: 'Logística',
      descripcion: 'Almacén',
    });
    req.flush({ ...DEPTOS[0], id: 9, codigo: 'LOG', nombre: 'Logística' });
    expect(closeSpy).toHaveBeenCalled();
    httpMock.verify();
  });
});
