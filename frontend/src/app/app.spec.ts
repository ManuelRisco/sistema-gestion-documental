import { BreakpointObserver } from '@angular/cdk/layout';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { App } from './app';
import { routes } from './app.routes';
import { AuthUserResponse } from './core/models';

const RESTORED_USER: AuthUserResponse = {
  id: 2,
  username: 'resp.contabilidad',
  email: 'contabilidad@tecnofilm.com.pe',
  nombres: 'María',
  apellidos: 'Quispe',
  departamentoId: 2,
  departamentoCodigo: 'CONT',
  departamentoNombre: 'Contabilidad',
  roles: ['RESPONSABLE_AREA'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

describe('App (integración de arranque y rutas)', () => {
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: BreakpointObserver,
          useValue: {
            observe: () => of({ matches: false, breakpoints: {} }),
          },
        },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería restaurar la sesión tras recarga y entrar directo a Dashboard sin pasar por Login', async () => {
    const fixture = TestBed.createComponent(App);
    const navPromise = router.navigateByUrl('/dashboard');

    await vi.waitFor(() => {
      const req = httpMock.expectOne('/api/auth/csrf');
      req.flush({
        headerName: 'X-XSRF-TOKEN',
        parameterName: '_csrf',
        token: 'restored-csrf',
      });
    });

    await vi.waitFor(() => {
      const req = httpMock.expectOne('/api/auth/me');
      req.flush(RESTORED_USER);
    });

    await navPromise;
    fixture.detectChanges();

    await vi.waitFor(() => {
      const dashReq = httpMock.expectOne('/api/dashboard/resumen');
      dashReq.flush({
        totalDocumentos: 1,
        almacenamientoBytes: 1024,
        porDepartamento: [{ id: 2, codigo: 'CONT', nombre: 'Contabilidad', total: 1 }],
        porCategoria: [{ id: 1, codigo: 'FACT', nombre: 'Facturas', total: 1 }],
        ocr: { pendientes: 0, procesando: 0, completados: 1, errores: 0 },
        ocrTecnico: null,
        documentosRecientes: [],
      });
    });

    fixture.detectChanges();
    await fixture.whenStable();

    expect(router.url).toBe('/dashboard');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('María Quispe');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Dashboard');
  });

  it('debería redirigir a /login si la sesión inicial responde 401 al recargar la página', async () => {
    const fixture = TestBed.createComponent(App);
    const navPromise = router.navigateByUrl('/documentos');

    await vi.waitFor(() => {
      const req = httpMock.expectOne('/api/auth/csrf');
      req.flush({
        headerName: 'X-XSRF-TOKEN',
        parameterName: '_csrf',
        token: 'anon-csrf',
      });
    });

    await vi.waitFor(() => {
      const req = httpMock.expectOne('/api/auth/me');
      req.flush(
        { status: 401, message: 'No autenticado' },
        { status: 401, statusText: 'Unauthorized' },
      );
    });

    await navPromise;
    fixture.detectChanges();
    await fixture.whenStable();

    expect(router.url).toBe('/login?redirect=%2Fdocumentos');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Iniciar sesión');
  });
});
