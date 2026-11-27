import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthUserResponse, DashboardResumenResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { DashboardComponent } from './dashboard.component';

registerLocaleData(localeEsPe);

const ADMIN_USER: AuthUserResponse = {
  id: 1,
  username: 'admin.ti',
  email: 'admin@tecnofilm.com.pe',
  nombres: 'Admin',
  apellidos: 'TI',
  departamentoId: 1,
  departamentoCodigo: 'SIS',
  departamentoNombre: 'Sistemas',
  roles: ['ADMIN_TI'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

const MANAGER_USER: AuthUserResponse = {
  ...ADMIN_USER,
  id: 2,
  username: 'resp.contabilidad',
  roles: ['RESPONSABLE_AREA'],
  departamentoId: 2,
  departamentoCodigo: 'CONT',
  departamentoNombre: 'Contabilidad',
};

const EMPLOYEE_USER: AuthUserResponse = {
  ...ADMIN_USER,
  id: 3,
  username: 'emp.ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
};

const MOCK_ADMIN_DATA: DashboardResumenResponse = {
  totalDocumentos: 5,
  almacenamientoBytes: 1536,
  porDepartamento: [
    { id: 2, codigo: 'CONT', nombre: 'Contabilidad', total: 3 },
    { id: 5, codigo: 'VEN', nombre: 'Ventas', total: 2 },
  ],
  porCategoria: [
    { id: 1, codigo: 'FACT', nombre: 'Facturas', total: 4 },
    { id: 2, codigo: 'CONT', nombre: 'Contratos', total: 1 },
  ],
  ocr: { pendientes: 1, procesando: 1, completados: 2, errores: 1 },
  ocrTecnico: {
    enabled: true,
    tesseractDisponible: true,
    idiomaDisponible: true,
    idiomaConfigurado: 'spa',
    erroresConfiguracion: [],
  },
  documentosRecientes: [
    {
      id: 42,
      codigo: 'DOC-CONT-2026-0042',
      nombre: 'Comprobante Marzo',
      departamentoNombre: 'Contabilidad',
      fechaDocumento: '2026-11-26',
      estado: 'ACTIVO',
      nivelConfidencialidad: 'DEPARTAMENTAL',
    },
  ],
};

describe('DashboardComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DashboardComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'es-PE' },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería mostrar estado de carga y luego tarjetas, gráficos, estado OCR y tabla para ADMIN_TI', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(DashboardComponent);
    fixture.detectChanges();

    const loadingEl = fixture.nativeElement as HTMLElement;
    expect(loadingEl.querySelector('app-loading-state')).toBeTruthy();

    httpMock.expectOne('/api/dashboard/resumen').flush(MOCK_ADMIN_DATA);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('h1')?.textContent?.trim()).toBe('Dashboard');

    const kpis = el.querySelectorAll('.tf-kpi-card');
    expect(kpis.length).toBe(4);
    expect(el.textContent).toContain('Documentos registrados');
    expect(el.textContent).toContain('Almacenamiento utilizado');
    expect(el.textContent).toContain('1.50 KB');
    expect(el.textContent).toContain('OCR pendiente');
    expect(el.textContent).toContain('OCR completado');

    const charts = el.querySelectorAll('app-dashboard-chart');
    expect(charts.length).toBe(2);
    expect(el.textContent).toContain('Por departamento');
    expect(el.textContent).toContain('Por categoría');

    expect(el.textContent).toContain('Estado OCR');
    expect(el.textContent).toContain('Pendientes');
    expect(el.textContent).toContain('Procesando');
    expect(el.textContent).toContain('Errores');

    expect(el.textContent).toContain('DOC-CONT-2026-0042');
    expect(el.textContent).toContain('Comprobante Marzo');
    const openLink = el.querySelector('.tf-recent-table a') as HTMLAnchorElement;
    expect(openLink.getAttribute('href')).toContain('/documentos/42');
  });

  it('debería ocultar estado técnico OCR para RESPONSABLE_AREA', () => {
    authService.setAuthenticatedUser(MANAGER_USER);

    const fixture = TestBed.createComponent(DashboardComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/resumen').flush({
      ...MOCK_ADMIN_DATA,
      ocrTecnico: null,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelectorAll('.tf-kpi-card').length).toBe(4);
    expect(el.querySelectorAll('app-dashboard-chart').length).toBe(2);
    expect(el.textContent).toContain('Estado OCR');
    expect(el.textContent).not.toContain('Motor OCR');
  });

  it('debería mostrar vista simplificada para EMPLEADO (solo documentos disponibles y recientes)', () => {
    authService.setAuthenticatedUser(EMPLOYEE_USER);

    const fixture = TestBed.createComponent(DashboardComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/resumen').flush({
      ...MOCK_ADMIN_DATA,
      totalDocumentos: 2,
      ocrTecnico: null,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelectorAll('.tf-kpi-card').length).toBe(1);
    expect(el.textContent).toContain('Documentos disponibles');
    expect(el.querySelectorAll('app-dashboard-chart').length).toBe(0);
    expect(el.querySelector('.tf-ocr-panel')).toBeNull();
    expect(el.textContent).toContain('Documentos recientes');
  });

  it('debería mostrar estado vacío cuando no hay documentos visibles', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(DashboardComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/resumen').flush({
      totalDocumentos: 0,
      almacenamientoBytes: 0,
      porDepartamento: [],
      porCategoria: [],
      ocr: { pendientes: 0, procesando: 0, completados: 0, errores: 0 },
      ocrTecnico: null,
      documentosRecientes: [],
    } satisfies DashboardResumenResponse);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('app-empty-state')).toBeTruthy();
    expect(el.textContent).toContain('Sin documentos');
  });

  it('debería gestionar error HTTP y permitir reintentar o actualizar estadísticas', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(DashboardComponent);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/dashboard/resumen')
      .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown Error' });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('No se pudo conectar con el servidor.');

    const retryBtn = el.querySelector('.tf-dashboard__error button') as HTMLButtonElement;
    retryBtn.click();
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/resumen').flush(MOCK_ADMIN_DATA);
    fixture.detectChanges();
    expect(el.querySelector('.tf-kpi-card__value')?.textContent?.trim()).toBe('5');

    // Actualizar estadísticas desde el botón Actualizar
    const refreshBtn = el.querySelector('.tf-dashboard__refresh') as HTMLButtonElement;
    refreshBtn.click();
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/resumen').flush({
      ...MOCK_ADMIN_DATA,
      totalDocumentos: 9,
    });
    fixture.detectChanges();
    expect(el.querySelector('.tf-kpi-card__value')?.textContent?.trim()).toBe('9');
  });
});
