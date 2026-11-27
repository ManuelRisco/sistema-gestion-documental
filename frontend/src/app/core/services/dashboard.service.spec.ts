import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { DashboardResumenResponse } from '../models';
import { DashboardService } from './dashboard.service';

const MOCK_RESUMEN: DashboardResumenResponse = {
  totalDocumentos: 12,
  almacenamientoBytes: 204800,
  porDepartamento: [
    { id: 2, codigo: 'CONT', nombre: 'Contabilidad', total: 8 },
    { id: 5, codigo: 'VEN', nombre: 'Ventas', total: 4 },
  ],
  porCategoria: [
    { id: 1, codigo: 'FACT', nombre: 'Facturas', total: 7 },
    { id: 2, codigo: 'CONT', nombre: 'Contratos', total: 5 },
  ],
  ocr: { pendientes: 2, procesando: 1, completados: 8, errores: 1 },
  ocrTecnico: {
    enabled: true,
    tesseractDisponible: true,
    idiomaDisponible: true,
    idiomaConfigurado: 'spa',
    erroresConfiguracion: [],
  },
  documentosRecientes: [
    {
      id: 101,
      codigo: 'DOC-CONT-2026-0012',
      nombre: 'Factura Proveedor',
      departamentoNombre: 'Contabilidad',
      fechaDocumento: '2026-11-26',
      estado: 'ACTIVO',
      nivelConfidencialidad: 'DEPARTAMENTAL',
    },
  ],
};

describe('DashboardService', () => {
  let service: DashboardService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(DashboardService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería consumir GET /api/dashboard/resumen y devolver el resumen tipado', async () => {
    const promise = firstValueFrom(service.obtenerResumen());
    const req = httpMock.expectOne('/api/dashboard/resumen');
    expect(req.request.method).toBe('GET');
    req.flush(MOCK_RESUMEN);

    const data = await promise;
    expect(data.totalDocumentos).toBe(12);
    expect(data.porDepartamento.length).toBe(2);
    expect(data.documentosRecientes[0].codigo).toBe('DOC-CONT-2026-0012');
  });
});
