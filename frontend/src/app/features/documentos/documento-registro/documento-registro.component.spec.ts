import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import {
  AuthUserResponse,
  CategoriaResponse,
  DocumentoMetadataSugeridaResponse,
  EtiquetaResumenResponse,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { NotificationService } from '../../../core/services/notification.service';
import { DocumentoRegistroComponent } from './documento-registro.component';

const RESP_USER: AuthUserResponse = {
  id: 2,
  username: 'resp.contabilidad',
  email: 'resp@tecnofilm.com.pe',
  nombres: 'María',
  apellidos: 'Rojas',
  departamentoId: 2,
  departamentoCodigo: 'CONT',
  departamentoNombre: 'Contabilidad',
  roles: ['RESPONSABLE_AREA'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

const CATEGORIES: CategoriaResponse[] = [
  {
    id: 1,
    codigo: 'FACT',
    nombre: 'Facturas y Comprobantes',
    descripcion: null,
    requiereOcrPorDefecto: true,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
  {
    id: 2,
    codigo: 'MEMO',
    nombre: 'Memorandos y Oficios',
    descripcion: null,
    requiereOcrPorDefecto: true,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

const TAGS: EtiquetaResumenResponse[] = [
  { id: 1, nombre: 'Urgente', colorHex: '#C62828' },
  { id: 6, nombre: 'Vigente', colorHex: '#2E7D32' },
];

const MOCK_SUGGESTION: DocumentoMetadataSugeridaResponse = {
  analysisId: 'ana-uuid-1',
  sha256: 'sha-1',
  metodoExtraccion: 'TEXTO_NATIVO',
  confianzaOcrPromedio: null,
  tipoDocumentoDetectado: 'FACTURA_ELECTRONICA',
  categoriaSugeridaCodigo: 'FACT',
  rucEmisor: '20601234565',
  rucEmisorValido: true,
  razonSocialEmisor: 'POLIMEROS DEL SUR S.A.C.',
  serie: 'F001',
  correlativo: '00004567',
  numeroDocumento: 'F001-00004567',
  fechaEmision: '2026-11-26',
  moneda: 'PEN',
  baseImponible: 1000,
  igv: 180,
  importeTotal: 1180,
  clienteTipoDocumento: 'RUC',
  clienteNumeroDocumento: '20123456786',
  clienteNombre: 'TECNOFILM S.A.C.',
  camposReconocidos: ['tipoDocumentoDetectado', 'rucEmisor', 'razonSocialEmisor', 'serie', 'correlativo'],
  camposNoReconocidos: [],
  confianzaPorCampo: { rucEmisor: 0.98 },
  advertencias: [],
};

describe('DocumentoRegistroComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let router: Router;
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
      imports: [DocumentoRegistroComponent],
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
    authService = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
    authService.setAuthenticatedUser(RESP_USER);
  });

  afterEach(() => {
    httpMock.verify();
  });

  function initFixture() {
    const fixture = TestBed.createComponent(DocumentoRegistroComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/categorias?soloActivas=true').flush(CATEGORIES);
    httpMock.expectOne('/api/etiquetas').flush(TAGS);
    if (fixture.componentInstance['canManagePermissions']()) {
      httpMock.expectOne('/api/documentos/permisos/destinatarios-usuarios').flush([]);
      httpMock.expectOne('/api/departamentos?soloActivos=true').flush([]);
    }
    fixture.detectChanges();
    return fixture;
  }

  it('debería validar extensión y tamaño máximo de 25 MB', () => {
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    const badFile = new File(['script'], 'malware.exe', { type: 'application/octet-stream' });
    comp['asignarArchivo'](badFile);
    expect(comp['fileError']()).toBe('Formato no permitido');
    expect(notificationSpy.error).toHaveBeenCalledWith('Formato no permitido');

    const bigFile = new File(['x'], 'grande.pdf', { type: 'application/pdf' });
    Object.defineProperty(bigFile, 'size', { value: 26 * 1024 * 1024 });
    comp['asignarArchivo'](bigFile);
    expect(comp['fileError']()).toBe('Archivo demasiado grande');
    expect(notificationSpy.error).toHaveBeenCalledWith('Archivo demasiado grande');
  });

  it('debería adaptar campos contextuales según la categoría y subir multipart con progreso', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    comp['form'].controls.categoriaId.setValue(1);
    fixture.detectChanges();
    expect(comp['showCommercialFields']()).toBe(true);

    comp['form'].controls.categoriaId.setValue(2);
    fixture.detectChanges();
    expect(comp['showCommercialFields']()).toBe(false);

    comp['form'].controls.categoriaId.setValue(1);
    const pdf = new File(['%PDF-1.4'], 'factura-marzo.pdf', { type: 'application/pdf' });
    comp['asignarArchivo'](pdf);
    expect(comp['form'].controls.nombre.value).toBe('factura-marzo');

    httpMock.expectOne('/api/documentos/analizar').flush({
      ...MOCK_SUGGESTION,
      analysisId: null,
      numeroDocumento: null,
      razonSocialEmisor: null,
      rucEmisor: null,
      baseImponible: null,
      igv: null,
      importeTotal: null,
      moneda: null,
      clienteNumeroDocumento: null,
      clienteNombre: null,
      camposReconocidos: [],
      camposNoReconocidos: ['rucEmisor'],
    });

    comp['onSubmit']();
    expect(dialogOpenSpy).toHaveBeenCalledTimes(1);

    const req = httpMock.expectOne('/api/documentos?confirmarDuplicado=false');
    expect(req.request.method).toBe('POST');
    expect(req.request.body instanceof FormData).toBe(true);

    req.event({ type: HttpEventType.UploadProgress, loaded: 5, total: 10 });
    expect(comp['uploadProgress']()).toBe(50);

    req.flush({ id: 99, codigo: 'DOC-CONT-2026-0099' });
    expect(notificationSpy.success).toHaveBeenCalledWith('Documento registrado');
    expect(navSpy).toHaveBeenCalledWith(['/documentos']);
  });

  it('debería autocompletar formulario tras analizar PDF, conservar ediciones manuales y reutilizar analysisId', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    // Usuario edita proveedor antes de elegir archivo -> debe respetarse
    comp['form'].controls.proveedor.setValue('PROVEEDOR EDITADO MANUALMENTE');

    const pdf = new File(['%PDF-1.4'], 'scan.pdf', { type: 'application/pdf' });
    comp['asignarArchivo'](pdf);
    fixture.detectChanges();

    expect(comp['analyzing']()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Analizando documento...');

    httpMock.expectOne('/api/documentos/analizar').flush(MOCK_SUGGESTION);
    fixture.detectChanges();

    // Nunca guarda automáticamente
    httpMock.expectNone('/api/documentos');

    // Campos sugeridos autocompletados excepto el editado por el usuario
    expect(comp['form'].controls.categoriaId.value).toBe(1);
    expect(comp['form'].controls.rucEmisor.value).toBe('20601234565');
    expect(comp['form'].controls.numeroDocumento.value).toBe('F001-00004567');
    expect(comp['form'].controls.fechaDocumento.value).toBe('2026-11-26');
    expect(comp['form'].controls.proveedor.value).toBe('PROVEEDOR EDITADO MANUALMENTE');
    expect(comp['isSuggested']('rucEmisor')).toBe(true);
    expect(comp['isSuggested']('proveedor')).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Datos reconocidos. Revisar datos.');

    // Corrección manual posterior del RUC quita indicador "Sugerido"
    comp['form'].controls.rucEmisor.setValue('20554433228');
    expect(comp['isSuggested']('rucEmisor')).toBe(false);

    // Metadatos adicionales (IGV, Moneda, Total) rellenados
    expect(comp['metadatosArray'].length).toBe(7);

    // Usuario confirma registro manualmente -> envía analysisId=ana-uuid-1
    comp['onSubmit']();
    const req = httpMock.expectOne('/api/documentos?confirmarDuplicado=false&analysisId=ana-uuid-1');
    req.flush({ id: 120, codigo: 'DOC-CONT-2026-0120' });
    expect(navSpy).toHaveBeenCalledWith(['/documentos']);
  });

  it('debería permitir continuar manualmente si falla el análisis OCR y mostrar campos sin reconocer', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    const img = new File(['img'], 'foto.jpg', { type: 'image/jpeg' });
    comp['asignarArchivo'](img);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/documentos/analizar')
      .flush({ message: 'No se pudo analizar' }, { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();

    expect(comp['analyzing']()).toBe(false);
    expect(comp['analysisError']()).toBe('No se pudo analizar');
    expect(fixture.nativeElement.textContent).toContain('No se pudo analizar');

    // Completa manualmente y guarda sin analysisId
    comp['form'].controls.categoriaId.setValue(2);
    comp['form'].controls.nombre.setValue('Registro manual tras fallo OCR');
    comp['onSubmit']();

    const saveReq = httpMock.expectOne('/api/documentos?confirmarDuplicado=false');
    saveReq.flush({ id: 121, codigo: 'DOC-CONT-2026-0121' });
    expect(navSpy).toHaveBeenCalledWith(['/documentos']);
  });

  it('debería mostrar diálogo "Este archivo ya existe." en HTTP 409 y reenviar con confirmarDuplicado=true', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    comp['form'].controls.categoriaId.setValue(1);
    comp['asignarArchivo'](new File(['%PDF'], 'duplicado.pdf', { type: 'application/pdf' }));
    httpMock.expectOne('/api/documentos/analizar').flush({
      ...MOCK_SUGGESTION,
      analysisId: 'ana-dup',
    });

    comp['onSubmit']();

    const firstReq = httpMock.expectOne('/api/documentos?confirmarDuplicado=false&analysisId=ana-dup');
    firstReq.flush(
      {
        status: 409,
        message: 'El contenido ya existe',
        duplicadoDetectado: true,
        sha256: 'hash',
        cantidadCoincidencias: 1,
        documentosCoincidentesVisibles: ['DOC-CONT-2026-0001'],
      },
      { status: 409, statusText: 'Conflict' },
    );

    expect(notificationSpy.warning).toHaveBeenCalledWith('Documento duplicado');
    expect(dialogOpenSpy).toHaveBeenCalledTimes(2);
    expect(dialogOpenSpy.mock.calls[1][1].data.title).toBe('Este archivo ya existe.');

    const secondReq = httpMock.expectOne('/api/documentos?confirmarDuplicado=true&analysisId=ana-dup');
    secondReq.flush({ id: 100, codigo: 'DOC-CONT-2026-0100' });
    expect(notificationSpy.success).toHaveBeenCalledWith('Documento registrado');
    expect(navSpy).toHaveBeenCalledWith(['/documentos']);
  });

  it('debería permitir cancelar una subida activa y manejar errores del backend', () => {
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    comp['form'].controls.categoriaId.setValue(1);
    comp['asignarArchivo'](new File(['word'], 'memo.docx', { type: 'application/octet-stream' }));
    // DOCX no debe disparar análisis preliminar OCR
    httpMock.expectNone('/api/documentos/analizar');

    comp['onSubmit']();

    const req = httpMock.expectOne('/api/documentos?confirmarDuplicado=false');
    comp['cancelarSubida']();
    expect(req.cancelled).toBe(true);
    expect(notificationSpy.warning).toHaveBeenCalledWith('Subida cancelada');

    comp['onSubmit']();
    const errReq = httpMock.expectOne('/api/documentos?confirmarDuplicado=false');
    errReq.flush(
      { status: 400, message: 'Archivo corrupto o inválido' },
      { status: 400, statusText: 'Bad Request' },
    );
    expect(comp['submitError']()).toBe('Archivo corrupto o inválido');
    expect(notificationSpy.error).toHaveBeenCalledWith('Archivo corrupto o inválido');
  });

  it('debería enviar permisosIniciales configurados desde /documentos/nuevo y ocultar el panel para EMPLEADO', async () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = initFixture();
    const comp = fixture.componentInstance;

    expect(fixture.nativeElement.querySelector('app-documento-permisos')).toBeTruthy();

    comp['form'].patchValue({
      nombre: 'Contrato con permisos iniciales',
      categoriaId: 1,
      nivelConfidencialidad: 'CONFIDENCIAL',
    });
    comp['asignarArchivo'](new File(['word'], 'contrato.docx', { type: 'application/octet-stream' }));
    comp['onPermisosDraftChange']([
      {
        usuarioId: 3,
        departamentoId: null,
        puedeVer: true,
        puedeDescargar: false,
        puedeEditar: true,
        motivo: 'Edición inicial',
        expiraEn: null,
      },
    ]);

    comp['onSubmit']();
    expect(dialogOpenSpy).toHaveBeenCalled();
    expect(dialogOpenSpy.mock.calls[0][1].data.details).toContain('Permisos: 1');

    const req = httpMock.expectOne('/api/documentos?confirmarDuplicado=false');
    const body = req.request.body as FormData;
    const metaBlob = body.get('metadata') as Blob;
    const parsed = JSON.parse(await metaBlob.text()) as { permisosIniciales?: unknown[] };
    expect(parsed.permisosIniciales).toEqual([
      {
        usuarioId: 3,
        departamentoId: null,
        puedeVer: true,
        puedeDescargar: false,
        puedeEditar: true,
        motivo: 'Edición inicial',
        expiraEn: null,
      },
    ]);

    req.flush({ id: 130, codigo: 'DOC-CONT-2026-0130' });
    expect(navSpy).toHaveBeenCalledWith(['/documentos']);

    // EMPLEADO no debe ver ni consultar destinatarios de permisos en /documentos/nuevo
    authService.setAuthenticatedUser({
      ...RESP_USER,
      id: 3,
      username: 'emp.ventas',
      roles: ['EMPLEADO'],
    });
    const empFixture = initFixture();
    expect(empFixture.nativeElement.querySelector('app-documento-permisos')).toBeFalsy();
  });
});
