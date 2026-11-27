import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import {
  AuthUserResponse,
  CategoriaResponse,
  DepartamentoResponse,
  DocumentoResponse,
  PageResponse,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { DocumentosListComponent } from './documentos-list.component';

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

const EMPLOYEE_NO_UPLOAD: AuthUserResponse = {
  ...ADMIN_USER,
  id: 3,
  username: 'emp.ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
};

const MOCK_CATEGORIES: CategoriaResponse[] = [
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

const MOCK_DEPARTMENTS: DepartamentoResponse[] = [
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

const MOCK_DOCS_PAGE: PageResponse<DocumentoResponse> = {
  content: [
    {
      id: 10,
      codigo: 'DOC-CONT-2026-0010',
      nombre: 'Factura Proveedor ABC',
      descripcion: null,
      categoriaId: 1,
      categoriaCodigo: 'FACT',
      categoriaNombre: 'Facturas',
      departamentoId: 2,
      departamentoCodigo: 'CONT',
      departamentoNombre: 'Contabilidad',
      fechaDocumento: '2026-11-26',
      numeroDocumento: 'F001-120',
      proveedor: 'ABC SAC',
      rucEmisor: '20111222333',
      nivelConfidencialidad: 'DEPARTAMENTAL',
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
};

describe('DocumentosListComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DocumentosListComponent],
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

  it('debería listar documentos paginados, aplicar filtros backend y paginar', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(DocumentosListComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=true').flush(MOCK_CATEGORIES);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(MOCK_DEPARTMENTS);
    httpMock
      .expectOne('/api/documentos?page=0&size=20&sort=creadoEn,desc')
      .flush(MOCK_DOCS_PAGE);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('DOC-CONT-2026-0010');
    expect(el.textContent).toContain('Factura Proveedor ABC');
    expect(el.textContent).toContain('Registrar documento');

    // Filtrar por término, categoría y estado -> llama /api/documentos/buscar
    const comp = fixture.componentInstance;
    comp['filterForm'].patchValue({
      termino: 'Factura',
      categoriaId: 1,
      estado: 'ACTIVO',
    });
    comp['aplicarFiltros']();

    const searchReq = httpMock.expectOne((req) => req.url === '/api/documentos/buscar');
    expect(searchReq.request.params.get('nombre')).toBe('Factura');
    expect(searchReq.request.params.get('categoriaId')).toBe('1');
    expect(searchReq.request.params.get('estado')).toBe('ACTIVO');
    searchReq.flush({ ...MOCK_DOCS_PAGE, totalElements: 25 });
    fixture.detectChanges();

    // Cambiar página -> vuelve a consultar /api/documentos/buscar con page=1
    comp['onPageChange']({ pageIndex: 1, pageSize: 10, length: 25 });
    const pageReq = httpMock.expectOne((req) => req.url === '/api/documentos/buscar');
    expect(pageReq.request.params.get('page')).toBe('1');
    expect(pageReq.request.params.get('size')).toBe('10');
    pageReq.flush(MOCK_DOCS_PAGE);
  });

  it('debería ocultar botón Registrar y filtro de departamento para EMPLEADO sin permiso', () => {
    authService.setAuthenticatedUser(EMPLOYEE_NO_UPLOAD);

    const fixture = TestBed.createComponent(DocumentosListComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=true').flush(MOCK_CATEGORIES);
    httpMock.expectNone('/api/departamentos?soloActivos=true');
    httpMock
      .expectOne('/api/documentos?page=0&size=20&sort=creadoEn,desc')
      .flush({ ...MOCK_DOCS_PAGE, content: [], totalElements: 0 });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.tf-docs-register-btn')).toBeNull();
    expect(el.textContent).toContain('Sin documentos');
  });

  it('debería mostrar error HTTP cuando falla la consulta de documentos', () => {
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(DocumentosListComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/categorias?soloActivas=true').flush([]);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush([]);
    httpMock
      .expectOne('/api/documentos?page=0&size=20&sort=creadoEn,desc')
      .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown Error' });
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'No se pudo conectar con el servidor.',
    );
  });
});
