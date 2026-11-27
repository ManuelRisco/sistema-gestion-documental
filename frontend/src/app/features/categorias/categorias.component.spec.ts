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
import { AuthUserResponse, CategoriaResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { NotificationService } from '../../core/services/notification.service';
import {
  CategoriaFormDialogComponent,
  CategoriaFormDialogData,
} from './components/categoria-form-dialog/categoria-form-dialog.component';
import { CategoriasComponent } from './categorias.component';

const CATEGORIAS: CategoriaResponse[] = [
  {
    id: 1,
    codigo: 'FACT',
    nombre: 'Facturas',
    descripcion: 'Comprobantes tributarios',
    requiereOcrPorDefecto: true,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
  {
    id: 2,
    codigo: 'MEMO',
    nombre: 'Memorandos',
    descripcion: null,
    requiereOcrPorDefecto: false,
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

describe('CategoriasComponent', () => {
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
      imports: [CategoriasComponent],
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

  it('debería listar categorías con descripción, filtrar y confirmar antes de desactivar', () => {
    const fixture = TestBed.createComponent(CategoriasComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=false').flush(CATEGORIAS);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('FACT');
    expect(el.textContent).toContain('Comprobantes tributarios');
    expect(el.textContent).toContain('Memorandos');

    const comp = fixture.componentInstance;
    comp['filterForm'].controls.termino.setValue('tributarios');
    comp['onSearchChange']();
    fixture.detectChanges();
    expect(comp['filteredCategorias']().length).toBe(1);

    comp['toggleEstado'](CATEGORIAS[0]);
    expect(dialogOpenSpy).toHaveBeenCalled();
    expect(dialogOpenSpy.mock.calls[0][1].data.title).toBe('Desactivar categoría');

    const patchReq = httpMock.expectOne('/api/categorias/1/estado');
    expect(patchReq.request.body).toEqual({ activo: false });
    patchReq.flush({ ...CATEGORIAS[0], activo: false });
    expect(notificationSpy.success).toHaveBeenCalledWith('Categoría desactivada');
  });

  it('debería manejar errores HTTP y proteger /categorias para roles no autorizados', async () => {
    const fixture = TestBed.createComponent(CategoriasComponent);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/categorias?soloActivas=false')
      .flush({ message: 'Denegado' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain(
      'Sin autorización para administrar categorías.',
    );

    const authService = TestBed.inject(AuthService);
    const router = TestBed.inject(Router);
    authService.setAuthenticatedUser(EMP_USER);

    const mainRoute = routes.find((r) => r.path === '');
    const catRoute = mainRoute?.children?.find((r) => r.path === 'categorias');
    const guard = catRoute!.canActivate![0] as CanActivateFn;

    const result = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/categorias' } as RouterStateSnapshot),
      ),
    );
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/dashboard');
  });
});

describe('CategoriaFormDialogComponent', () => {
  it('debería editar categoría respetando requiereOcrPorDefecto', async () => {
    const closeSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [CategoriaFormDialogComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: { close: closeSpy } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { mode: 'edit', categoria: CATEGORIAS[0] } satisfies CategoriaFormDialogData,
        },
        {
          provide: NotificationService,
          useValue: { success: vi.fn(), warning: vi.fn(), error: vi.fn(), info: vi.fn() },
        },
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CategoriaFormDialogComponent);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['form'].patchValue({
      nombre: 'Facturas Electrónicas',
      requiereOcrPorDefecto: true,
    });
    comp['guardar']();

    const req = httpMock.expectOne('/api/categorias/1');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body.nombre).toBe('Facturas Electrónicas');
    req.flush({ ...CATEGORIAS[0], nombre: 'Facturas Electrónicas' });
    expect(closeSpy).toHaveBeenCalled();
    httpMock.verify();
  });
});
