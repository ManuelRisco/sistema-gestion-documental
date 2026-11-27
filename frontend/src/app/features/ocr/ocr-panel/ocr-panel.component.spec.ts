import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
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
import { firstValueFrom, isObservable } from 'rxjs';
import { vi } from 'vitest';
import { AuthUserResponse, OcrStatusResponse } from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { NotificationService } from '../../../core/services/notification.service';
import { routes } from '../../../app.routes';
import { OcrPanelComponent } from './ocr-panel.component';

async function resolveGuardResult(result: MaybeAsync<GuardResult>): Promise<GuardResult> {
  if (isObservable(result)) {
    return firstValueFrom(result);
  }
  return result;
}

registerLocaleData(localeEsPe);

const OCR_STATUS_OK: OcrStatusResponse = {
  enabled: true,
  tesseractDisponible: true,
  ejecutableCliDisponible: true,
  tessdataDisponible: true,
  idiomaConfigurado: 'spa',
  idiomaDisponible: true,
  erroresConfiguracion: [],
  pendientes: 2,
  procesando: 1,
  completados: 18,
  errores: 0,
};

const EMPLOYEE_USER: AuthUserResponse = {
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

describe('OcrPanelComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [OcrPanelComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'es-PE' },
        {
          provide: NotificationService,
          useValue: {
            success: vi.fn(),
            warning: vi.fn(),
            error: vi.fn(),
            info: vi.fn(),
          },
        },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería cargar estado OCR y listado documental con acceso directo a la pestaña OCR', () => {
    const fixture = TestBed.createComponent(OcrPanelComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/ocr/estado').flush(OCR_STATUS_OK);
    httpMock.expectOne('/api/documentos?page=0&size=10&sort=actualizadoEn,desc').flush({
      content: [
        {
          id: 9,
          codigo: 'DOC-CONT-2026-0009',
          nombre: 'Factura Escaneada',
          descripcion: null,
          categoriaId: 1,
          categoriaCodigo: 'FACT',
          categoriaNombre: 'Facturas',
          departamentoId: 2,
          departamentoCodigo: 'CONT',
          departamentoNombre: 'Contabilidad',
          fechaDocumento: '2026-11-26',
          numeroDocumento: null,
          proveedor: null,
          rucEmisor: null,
          nivelConfidencialidad: 'DEPARTAMENTAL',
          estado: 'ACTIVO',
          origenRegistro: 'DIGITALIZACION_HISTORICA',
          conservarOriginalFisico: false,
          ubicacionFisica: null,
          metadatosExtra: null,
          versionActual: 2,
          registradoPorId: 2,
          registradoPorUsername: 'resp.contabilidad',
          registradoPorNombreCompleto: 'María Rojas',
          modificadoPorId: null,
          modificadoPorUsername: null,
          etiquetas: [],
          creadoEn: '2026-11-26T10:00:00',
          actualizadoEn: '2026-11-26T10:00:00',
        },
      ],
      page: 0,
      size: 10,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Pendientes');
    expect(el.textContent).toContain('Completados');
    expect(el.textContent).toContain('18');
    expect(el.textContent).toContain('Factura Escaneada');

    const link = el.querySelector('a[href="/documentos/9?tab=ocr"]');
    expect(link).toBeTruthy();
  });

  it('debería mostrar errores de configuración OCR y errores HTTP', () => {
    const fixture = TestBed.createComponent(OcrPanelComponent);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/ocr/estado')
      .flush({ message: 'Denegado' }, { status: 403, statusText: 'Forbidden' });
    httpMock
      .expectOne('/api/documentos?page=0&size=10&sort=actualizadoEn,desc')
      .flush({ message: 'Error' }, { status: 500, statusText: 'Error' });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Sin autorización para consultar el estado del motor OCR.');
    expect(el.textContent).toContain('No se pudieron cargar los documentos.');
  });

  it('debería restringir la ruta /ocr a ADMIN_TI y RESPONSABLE_AREA', async () => {
    const authService = TestBed.inject(AuthService);
    const router = TestBed.inject(Router);
    authService.setAuthenticatedUser(EMPLOYEE_USER);

    const mainRoute = routes.find((r) => r.path === '');
    const ocrRoute = mainRoute?.children?.find((r) => r.path === 'ocr');
    expect(ocrRoute?.canActivate?.length).toBe(1);

    const guard = ocrRoute!.canActivate![0] as CanActivateFn;
    const res = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guard({} as ActivatedRouteSnapshot, { url: '/ocr' } as RouterStateSnapshot),
      ),
    );
    expect(res instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(res as UrlTree)).toBe('/dashboard');
  });
});
