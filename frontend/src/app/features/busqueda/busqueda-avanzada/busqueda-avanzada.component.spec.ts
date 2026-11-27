import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthUserResponse, CategoriaResponse, DepartamentoResponse } from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { BusquedaAvanzadaComponent } from './busqueda-avanzada.component';

registerLocaleData(localeEsPe);

const ADMIN_USER: AuthUserResponse = {
  id: 1,
  username: 'admin.ti',
  email: 'admin@tecnofilm.com.pe',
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

const EMPLOYEE_USER: AuthUserResponse = {
  ...ADMIN_USER,
  id: 3,
  username: 'emp.ventas',
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
};

const CATEGORIES: CategoriaResponse[] = [
  {
    id: 1,
    codigo: 'FACT',
    nombre: 'Facturas',
    descripcion: null,
    requiereOcrPorDefecto: true,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

const DEPARTMENTS: DepartamentoResponse[] = [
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

describe('BusquedaAvanzadaComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BusquedaAvanzadaComponent],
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

  it('debería ejecutar búsqueda por metadatos combinados con paginación y ocultar departamento para EMPLEADO', () => {
    authService.setAuthenticatedUser(EMPLOYEE_USER);

    const fixture = TestBed.createComponent(BusquedaAvanzadaComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=true').flush(CATEGORIES);
    httpMock.expectNone('/api/departamentos?soloActivos=true');

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Ingresa criterios de búsqueda');

    const comp = fixture.componentInstance;
    comp['filterForm'].patchValue({
      nombre: 'Factura',
      rucEmisor: '20111222333',
      proveedor: 'Polimeros',
      numeroDocumento: 'F001-0010',
      categoriaId: 1,
      fechaDesde: '2026-01-01',
      fechaHasta: '2026-12-31',
    });
    comp['buscar']();

    const searchReq = httpMock.expectOne((r) => r.url === '/api/documentos/buscar');
    expect(searchReq.request.params.get('nombre')).toBe('Factura');
    expect(searchReq.request.params.get('rucEmisor')).toBe('20111222333');
    expect(searchReq.request.params.get('proveedor')).toBe('Polimeros');
    expect(searchReq.request.params.get('numeroDocumento')).toBe('F001-0010');
    expect(searchReq.request.params.get('categoriaId')).toBe('1');
    expect(searchReq.request.params.has('departamentoId')).toBe(false);

    searchReq.flush({
      content: [
        {
          id: 42,
          codigo: 'DOC-CONT-2026-0042',
          nombre: 'Factura Polimeros',
          descripcion: null,
          categoriaId: 1,
          categoriaCodigo: 'FACT',
          categoriaNombre: 'Facturas',
          departamentoId: 2,
          departamentoCodigo: 'CONT',
          departamentoNombre: 'Contabilidad',
          fechaDocumento: '2026-11-26',
          numeroDocumento: 'F001-0010',
          proveedor: 'Polimeros SAC',
          rucEmisor: '20111222333',
          nivelConfidencialidad: 'PUBLICO_INTERNO',
          estado: 'ACTIVO',
          origenRegistro: 'NUEVO_DOCUMENTO',
          conservarOriginalFisico: false,
          ubicacionFisica: null,
          metadatosExtra: null,
          versionActual: 1,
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
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
    fixture.detectChanges();

    expect(el.textContent).toContain('DOC-CONT-2026-0042');
    expect(el.textContent).toContain('Factura Polimeros');
    const openLink = el.querySelector('a[href="/documentos/42"]');
    expect(openLink).toBeTruthy();

    comp['onPageChange']({ pageIndex: 1, pageSize: 10, length: 15 });
    const pageReq = httpMock.expectOne((r) => r.url === '/api/documentos/buscar');
    expect(pageReq.request.params.get('page')).toBe('1');
    expect(pageReq.request.params.get('size')).toBe('10');
    pageReq.flush({
      content: [],
      page: 1,
      size: 10,
      totalElements: 15,
      totalPages: 2,
      first: false,
      last: true,
    });
  });

  it('debería ejecutar búsqueda FULLTEXT OCR y resaltar fragmento sin inyección HTML ni XSS', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(BusquedaAvanzadaComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=true').flush(CATEGORIES);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(DEPARTMENTS);

    const comp = fixture.componentInstance;
    comp['filterForm'].patchValue({
      contenido: 'polipropileno',
      departamentoId: 2,
    });
    comp['buscar']();

    const req = httpMock.expectOne((r) => r.url === '/api/documentos/buscar-contenido');
    expect(req.request.params.get('q')).toBe('polipropileno');
    expect(req.request.params.get('departamentoId')).toBe('2');

    req.flush({
      content: [
        {
          documentoId: 55,
          codigo: 'DOC-CONT-2026-0055',
          nombre: 'Ficha Técnica',
          departamentoId: 2,
          departamentoNombre: 'Contabilidad',
          categoriaId: 1,
          categoriaNombre: 'Facturas',
          fechaDocumento: '2026-11-26',
          numeroDocumento: null,
          rucEmisor: null,
          proveedor: null,
          nivelConfidencialidad: 'DEPARTAMENTAL',
          estado: 'ACTIVO',
          versionId: 101,
          numeroVersion: 1,
          estadoOcr: 'COMPLETADO',
          relevancia: 1.5,
          origenCoincidencia: 'TEXTO_CORREGIDO',
          fragmento: '...lámina polipropileno <script>alert(1)</script> industrial...',
        },
      ],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Texto corregido');
    expect(el.querySelector('mark.tf-match-highlight')?.textContent).toBe('polipropileno');
    // Inmunidad XSS: no se inyectan etiquetas <script> en el DOM, el payload se muestra como texto literal
    expect(el.querySelector('script')).toBeNull();
    expect(el.textContent).toContain('<script>alert(1)</script>');
    expect(el.querySelector('a[href="/documentos/55"]')).toBeTruthy();
  });

  it('debería mostrar estado vacío sin resultados y manejar errores HTTP', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(BusquedaAvanzadaComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=true').flush(CATEGORIES);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(DEPARTMENTS);

    const comp = fixture.componentInstance;
    comp['filterForm'].patchValue({ contenido: 'inexistente' });
    comp['buscar']();

    httpMock
      .expectOne((r) => r.url === '/api/documentos/buscar-contenido')
      .flush({ message: 'Error' }, { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('No se pudo completar la búsqueda.');

    comp['ejecutarBusqueda']();
    httpMock.expectOne((r) => r.url === '/api/documentos/buscar-contenido').flush({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });
    fixture.detectChanges();

    expect(el.textContent).toContain('Sin resultados');
  });
});
