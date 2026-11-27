import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { AuditoriaService } from './auditoria.service';

describe('AuditoriaService', () => {
  let service: AuditoriaService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(AuditoriaService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería consultar GET /api/auditoria sin parámetros vacíos y con filtros combinados', async () => {
    const emptyPromise = firstValueFrom(
      service.listar({ usuarioId: null, accion: '   ', fechaDesde: '', fechaHasta: null }),
    );
    const emptyReq = httpMock.expectOne('/api/auditoria');
    expect(emptyReq.request.method).toBe('GET');
    expect(emptyReq.request.params.keys()).toEqual([]);
    emptyReq.flush({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });
    expect((await emptyPromise).content).toEqual([]);

    const filteredPromise = firstValueFrom(
      service.listar({
        usuarioId: 3,
        accion: 'CAMBIO_PASSWORD',
        fechaDesde: '2026-11-01',
        fechaHasta: '2026-11-26',
        page: 1,
        size: 10,
        sort: 'fechaEvento,desc',
      }),
    );

    const filteredReq = httpMock.expectOne((r) => r.url === '/api/auditoria');
    expect(filteredReq.request.params.get('usuarioId')).toBe('3');
    expect(filteredReq.request.params.get('accion')).toBe('CAMBIO_PASSWORD');
    expect(filteredReq.request.params.get('fechaDesde')).toBe('2026-11-01');
    expect(filteredReq.request.params.get('fechaHasta')).toBe('2026-11-26');
    expect(filteredReq.request.params.get('page')).toBe('1');
    expect(filteredReq.request.params.get('size')).toBe('10');
    expect(filteredReq.request.params.get('sort')).toBe('fechaEvento,desc');
    filteredReq.flush({
      content: [],
      page: 1,
      size: 10,
      totalElements: 12,
      totalPages: 2,
      first: false,
      last: true,
    });
    expect((await filteredPromise).totalElements).toBe(12);
  });
});
