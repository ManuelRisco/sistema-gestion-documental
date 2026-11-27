import { HttpEventType, HttpResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { DocumentoResponse, EtiquetaResumenResponse, PageResponse } from '../models';
import { CatalogoService } from './catalogo.service';
import { DocumentoService } from './documento.service';
import { EtiquetaService } from './etiqueta.service';

const MOCK_PAGE: PageResponse<DocumentoResponse> = {
  content: [],
  page: 0,
  size: 20,
  totalElements: 0,
  totalPages: 0,
  first: true,
  last: true,
};

describe('DocumentoService, EtiquetaService y CatalogoService', () => {
  let documentoService: DocumentoService;
  let etiquetaService: EtiquetaService;
  let catalogoService: CatalogoService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    documentoService = TestBed.inject(DocumentoService);
    etiquetaService = TestBed.inject(EtiquetaService);
    catalogoService = TestBed.inject(CatalogoService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('EtiquetaService y CatalogoService deben consultar etiquetas, categorías y departamentos activos', async () => {
    const tagsPromise = firstValueFrom(etiquetaService.listarActivas());
    const reqTags = httpMock.expectOne('/api/etiquetas');
    expect(reqTags.request.method).toBe('GET');
    const tags: EtiquetaResumenResponse[] = [{ id: 1, nombre: 'Urgente', colorHex: '#C62828' }];
    reqTags.flush(tags);
    expect(await tagsPromise).toEqual(tags);

    const catsPromise = firstValueFrom(catalogoService.listarCategorias(true));
    const reqCats = httpMock.expectOne('/api/categorias?soloActivas=true');
    reqCats.flush([]);
    expect(await catsPromise).toEqual([]);

    const depsPromise = firstValueFrom(catalogoService.listarDepartamentos(true));
    const reqDeps = httpMock.expectOne('/api/departamentos?soloActivos=true');
    reqDeps.flush([]);
    expect(await depsPromise).toEqual([]);
  });

  it('DocumentoService.listar y buscar deben enviar paginación, ordenamiento y filtros al backend', async () => {
    const listPromise = firstValueFrom(
      documentoService.listar({ page: 1, size: 10, sort: 'fechaDocumento,desc' }),
    );
    const listReq = httpMock.expectOne('/api/documentos?page=1&size=10&sort=fechaDocumento,desc');
    expect(listReq.request.method).toBe('GET');
    listReq.flush(MOCK_PAGE);
    expect(await listPromise).toEqual(MOCK_PAGE);

    const searchPromise = firstValueFrom(
      documentoService.buscar(
        {
          nombre: 'Factura',
          categoriaId: 1,
          departamentoId: 2,
          estado: 'ACTIVO',
          fechaDesde: '2026-11-01',
        },
        { page: 0, size: 20, sort: 'creadoEn,desc' },
      ),
    );

    const searchReq = httpMock.expectOne((req) => req.url === '/api/documentos/buscar');
    expect(searchReq.request.params.get('nombre')).toBe('Factura');
    expect(searchReq.request.params.get('categoriaId')).toBe('1');
    expect(searchReq.request.params.get('departamentoId')).toBe('2');
    expect(searchReq.request.params.get('estado')).toBe('ACTIVO');
    expect(searchReq.request.params.get('fechaDesde')).toBe('2026-11-01');
    expect(searchReq.request.params.has('rucEmisor')).toBe(false);
    searchReq.flush(MOCK_PAGE);
    expect(await searchPromise).toEqual(MOCK_PAGE);
  });

  it('DocumentoService.registrarConArchivo debe enviar FormData multipart con progreso y confirmarDuplicado', () => {
    const file = new File(['contenido'], 'factura.pdf', { type: 'application/pdf' });
    const events: unknown[] = [];

    documentoService
      .registrarConArchivo(
        {
          nombre: 'Factura 001',
          categoriaId: 1,
          departamentoId: 2,
          fechaDocumento: '2026-11-26',
          nivelConfidencialidad: 'DEPARTAMENTAL',
        },
        file,
        { confirmarDuplicado: true },
      )
      .subscribe((ev) => events.push(ev));

    const req = httpMock.expectOne('/api/documentos?confirmarDuplicado=true');
    expect(req.request.method).toBe('POST');
    expect(req.request.reportProgress).toBe(true);
    expect(req.request.body instanceof FormData).toBe(true);
    const body = req.request.body as FormData;
    expect(body.has('metadata')).toBe(true);
    expect(body.has('archivo')).toBe(true);

    req.event({ type: HttpEventType.UploadProgress, loaded: 5, total: 10 });
    req.flush({ id: 50, codigo: 'DOC-CONT-2026-0050' });

    expect(events.some((e) => (e as { type: number }).type === HttpEventType.UploadProgress)).toBe(true);
    expect(events.some((e) => e instanceof HttpResponse)).toBe(true);
  });

  it('DocumentoService debe soportar detalle, edición, archivado, versiones, streaming y permisos', async () => {
    const detPromise = firstValueFrom(documentoService.obtenerPorId(10));
    httpMock.expectOne('/api/documentos/10').flush({ id: 10, codigo: 'DOC-10' });
    expect((await detPromise).id).toBe(10);

    const updPromise = firstValueFrom(
      documentoService.actualizar(10, {
        nombre: 'Actualizado',
        categoriaId: 1,
        fechaDocumento: '2026-11-26',
        nivelConfidencialidad: 'DEPARTAMENTAL',
      }),
    );
    const updReq = httpMock.expectOne('/api/documentos/10');
    expect(updReq.request.method).toBe('PUT');
    updReq.flush({ id: 10, nombre: 'Actualizado' });
    expect((await updPromise).nombre).toBe('Actualizado');

    const archPromise = firstValueFrom(documentoService.archivar(10));
    const archReq = httpMock.expectOne('/api/documentos/10/archivar');
    expect(archReq.request.method).toBe('PATCH');
    archReq.flush({ id: 10, estado: 'ARCHIVADO' });
    expect((await archPromise).estado).toBe('ARCHIVADO');

    const desarchPromise = firstValueFrom(documentoService.desarchivar(10));
    const desarchReq = httpMock.expectOne('/api/documentos/10/desarchivar');
    expect(desarchReq.request.method).toBe('PATCH');
    desarchReq.flush({ id: 10, estado: 'ACTIVO' });
    expect((await desarchPromise).estado).toBe('ACTIVO');

    const versPromise = firstValueFrom(documentoService.listarVersiones(10));
    httpMock.expectOne('/api/documentos/10/versiones').flush([{ id: 1, numeroVersion: 1 }]);
    expect((await versPromise).length).toBe(1);

    const blobPromise = firstValueFrom(
      documentoService.obtenerArchivo(10, { versionId: 1, preview: true }),
    );
    const blobReq = httpMock.expectOne('/api/documentos/10/versiones/1/archivo?preview=true');
    expect(blobReq.request.responseType).toBe('blob');
    blobReq.flush(new Blob(['pdf'], { type: 'application/pdf' }));
    expect((await blobPromise).body?.size).toBe(3);

    const verEvents: unknown[] = [];
    documentoService
      .subirNuevaVersion(10, new File(['v2'], 'v2.pdf', { type: 'application/pdf' }), {
        comentarioVersion: 'Ajuste',
        confirmarDuplicado: true,
      })
      .subscribe((ev) => verEvents.push(ev));
    const verPostReq = httpMock.expectOne(
      '/api/documentos/10/versiones?confirmarDuplicado=true&comentarioVersion=Ajuste',
    );
    expect(verPostReq.request.method).toBe('POST');
    verPostReq.flush({ id: 2, numeroVersion: 2 });
    expect(verEvents.some((e) => e instanceof HttpResponse)).toBe(true);

    const permPromise = firstValueFrom(documentoService.listarPermisos(10));
    httpMock.expectOne('/api/documentos/10/permisos').flush([]);
    expect(await permPromise).toEqual([]);

    const destPromise = firstValueFrom(documentoService.listarDestinatariosUsuarios(10));
    httpMock.expectOne('/api/documentos/10/permisos/destinatarios-usuarios').flush([]);
    expect(await destPromise).toEqual([]);

    const grantPromise = firstValueFrom(
      documentoService.otorgarPermiso(10, { usuarioId: 3, puedeVer: true }),
    );
    const grantReq = httpMock.expectOne('/api/documentos/10/permisos');
    expect(grantReq.request.method).toBe('POST');
    grantReq.flush({ id: 99, usuarioId: 3 });
    expect((await grantPromise).id).toBe(99);

    const revPromise = firstValueFrom(documentoService.revocarPermiso(10, 99));
    const revReq = httpMock.expectOne('/api/documentos/10/permisos/99');
    expect(revReq.request.method).toBe('DELETE');
    revReq.flush(null);
    await revPromise;
  });

  it('DocumentoService.analizarArchivo y registrarConArchivo con analysisId deben usar contratos reales', async () => {
    const file = new File(['%PDF'], 'factura.pdf', { type: 'application/pdf' });
    const analisisPromise = firstValueFrom(documentoService.analizarArchivo(file));

    const analyzeReq = httpMock.expectOne('/api/documentos/analizar');
    expect(analyzeReq.request.method).toBe('POST');
    expect(analyzeReq.request.body instanceof FormData).toBe(true);
    analyzeReq.flush({
      analysisId: 'ana-123',
      sha256: 'hash-123',
      metodoExtraccion: 'TEXTO_NATIVO',
      confianzaOcrPromedio: null,
      tipoDocumentoDetectado: 'FACTURA_ELECTRONICA',
      categoriaSugeridaCodigo: 'FACT',
      rucEmisor: '20601234565',
      rucEmisorValido: true,
      razonSocialEmisor: 'POLIMEROS SAC',
      serie: 'F001',
      correlativo: '00004567',
      numeroDocumento: 'F001-00004567',
      fechaEmision: '2026-11-26',
      moneda: 'PEN',
      baseImponible: 100,
      igv: 18,
      importeTotal: 118,
      clienteTipoDocumento: null,
      clienteNumeroDocumento: null,
      clienteNombre: null,
      camposReconocidos: ['rucEmisor'],
      camposNoReconocidos: [],
      confianzaPorCampo: { rucEmisor: 0.98 },
      advertencias: [],
    });

    const parsed = await analisisPromise;
    expect(parsed.analysisId).toBe('ana-123');

    documentoService
      .registrarConArchivo(
        {
          nombre: 'Factura F001-00004567',
          categoriaId: 1,
          departamentoId: 2,
          fechaDocumento: '2026-11-26',
          nivelConfidencialidad: 'DEPARTAMENTAL',
        },
        file,
        { confirmarDuplicado: false, analysisId: 'ana-123' },
      )
      .subscribe();

    const saveReq = httpMock.expectOne('/api/documentos?confirmarDuplicado=false&analysisId=ana-123');
    expect(saveReq.request.method).toBe('POST');
    saveReq.flush({ id: 77, codigo: 'DOC-CONT-2026-0077' });
  });
});
