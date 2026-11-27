import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SKIP_ERROR_TOAST } from '../interceptors/http-context.tokens';
import { OcrService } from './ocr.service';

describe('OcrService', () => {
  let service: OcrService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(OcrService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería consultar el estado global OCR', () => {
    let estado: string | undefined;
    service.obtenerEstado().subscribe((res) => (estado = res.idiomaConfigurado));

    const req = httpMock.expectOne('/api/ocr/estado');
    expect(req.request.method).toBe('GET');
    req.flush({
      enabled: true,
      tesseractDisponible: true,
      ejecutableCliDisponible: true,
      tessdataDisponible: true,
      idiomaConfigurado: 'spa',
      idiomaDisponible: true,
      erroresConfiguracion: [],
      pendientes: 1,
      procesando: 0,
      completados: 4,
      errores: 0,
    });

    expect(estado).toBe('spa');
  });

  it('debería consultar OCR actual y por versión respetando SKIP_ERROR_TOAST', () => {
    service.obtenerOcrActual(10, { skipErrorToast: true }).subscribe();
    const reqActual = httpMock.expectOne('/api/documentos/10/ocr');
    expect(reqActual.request.method).toBe('GET');
    expect(reqActual.request.context.get(SKIP_ERROR_TOAST)).toBe(true);
    reqActual.flush({ id: 1, documentoId: 10, versionId: 20, estado: 'COMPLETADO' });

    service.obtenerOcrPorVersion(10, 20).subscribe();
    const reqVer = httpMock.expectOne('/api/documentos/10/versiones/20/ocr');
    expect(reqVer.request.method).toBe('GET');
    expect(reqVer.request.context.get(SKIP_ERROR_TOAST)).toBe(false);
    reqVer.flush({ id: 1, documentoId: 10, versionId: 20, estado: 'COMPLETADO' });
  });

  it('debería reprocesar versión y guardar corrección manual', () => {
    service.reprocesarVersion(10, 20).subscribe();
    const reqReproc = httpMock.expectOne('/api/documentos/10/versiones/20/ocr/reprocesar');
    expect(reqReproc.request.method).toBe('POST');
    expect(reqReproc.request.body).toEqual({});
    reqReproc.flush({ id: 1, documentoId: 10, versionId: 20, estado: 'PENDIENTE' });

    service.guardarCorreccion(10, 20, { textoCorregido: 'Texto corregido' }).subscribe();
    const reqCorr = httpMock.expectOne('/api/documentos/10/versiones/20/ocr/correccion');
    expect(reqCorr.request.method).toBe('PUT');
    expect(reqCorr.request.body).toEqual({ textoCorregido: 'Texto corregido' });
    reqCorr.flush({ id: 1, documentoId: 10, versionId: 20, estado: 'COMPLETADO' });
  });

  it('debería enviar búsqueda FULLTEXT omitiendo filtros vacíos', () => {
    service
      .buscarContenido(
        {
          q: '  polipropileno  ',
          departamentoId: 2,
          categoriaId: null,
          rucEmisor: '20111222333',
          proveedor: '   ',
        },
        { page: 1, size: 10 },
      )
      .subscribe();

    const req = httpMock.expectOne((r) => r.url === '/api/documentos/buscar-contenido');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('q')).toBe('polipropileno');
    expect(req.request.params.get('departamentoId')).toBe('2');
    expect(req.request.params.get('rucEmisor')).toBe('20111222333');
    expect(req.request.params.get('page')).toBe('1');
    expect(req.request.params.get('size')).toBe('10');
    expect(req.request.params.has('categoriaId')).toBe(false);
    expect(req.request.params.has('proveedor')).toBe(false);
    req.flush({
      content: [],
      page: 1,
      size: 10,
      totalElements: 0,
      totalPages: 0,
      first: false,
      last: true,
    });
  });
});
