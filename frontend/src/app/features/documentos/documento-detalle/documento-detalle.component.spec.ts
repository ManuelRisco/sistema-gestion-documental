import { registerLocaleData } from '@angular/common';
import { HttpHeaders, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import {
  AuthUserResponse,
  CategoriaResponse,
  DocumentoResponse,
  DocumentoVersionResponse,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { NotificationService } from '../../../core/services/notification.service';
import { DocumentoDetalleComponent } from './documento-detalle.component';

registerLocaleData(localeEsPe);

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

const ADMIN_USER: AuthUserResponse = {
  ...RESP_USER,
  id: 1,
  username: 'admin.ti',
  departamentoId: 1,
  departamentoCodigo: 'SIS',
  departamentoNombre: 'Sistemas',
  roles: ['ADMIN_TI'],
};

const EMPLOYEE_USER: AuthUserResponse = {
  ...RESP_USER,
  id: 3,
  username: 'emp.ventas',
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
};

const DOC_DETAIL: DocumentoResponse = {
  id: 10,
  codigo: 'DOC-CONT-2026-0010',
  nombre: 'Comprobante Mensual',
  descripcion: null,
  categoriaId: 1,
  categoriaCodigo: 'FACT',
  categoriaNombre: 'Facturas',
  departamentoId: 2,
  departamentoCodigo: 'CONT',
  departamentoNombre: 'Contabilidad',
  fechaDocumento: '2026-11-26',
  numeroDocumento: 'F001-0100',
  proveedor: null,
  rucEmisor: null,
  nivelConfidencialidad: 'DEPARTAMENTAL',
  estado: 'ACTIVO',
  origenRegistro: 'NUEVO_DOCUMENTO',
  conservarOriginalFisico: false,
  ubicacionFisica: null,
  metadatosExtra: null,
  versionActual: 2,
  registradoPorId: 2,
  registradoPorUsername: 'resp.contabilidad',
  registradoPorNombreCompleto: 'María Rojas',
  modificadoPorId: null,
  modificadoPorUsername: null,
  etiquetas: [{ id: 1, nombre: 'Vigente', colorHex: '#2E7D32' }],
  creadoEn: '2026-11-26T09:30:00',
  actualizadoEn: '2026-11-26T10:00:00',
};

const PDF_V2: DocumentoVersionResponse = {
  id: 20,
  numeroVersion: 2,
  nombreOriginal: 'comprobante-v2.pdf',
  tipoMime: 'application/pdf',
  extension: 'pdf',
  tamanoBytes: 2048,
  sha256: 'abc',
  comentarioVersion: 'Corregido',
  esActual: true,
  estadoAntivirus: 'NO_ESCANEADO',
  subidoPorUsername: 'resp.contabilidad',
  creadoEn: '2026-11-26T10:00:00',
};

const PNG_V1: DocumentoVersionResponse = {
  ...PDF_V2,
  id: 19,
  numeroVersion: 1,
  nombreOriginal: 'scan-v1.png',
  tipoMime: 'image/png',
  extension: 'png',
  esActual: false,
};

const DOCX_V1: DocumentoVersionResponse = {
  ...PDF_V2,
  id: 18,
  numeroVersion: 1,
  nombreOriginal: 'contrato.docx',
  tipoMime: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  extension: 'docx',
  esActual: true,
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

describe('DocumentoDetalleComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let dialogOpenSpy: ReturnType<typeof vi.fn>;
  let createObjectUrlSpy: ReturnType<typeof vi.fn>;
  let revokeObjectUrlSpy: ReturnType<typeof vi.fn>;
  let notificationSpy: {
    success: ReturnType<typeof vi.fn>;
    warning: ReturnType<typeof vi.fn>;
    error: ReturnType<typeof vi.fn>;
    info: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    dialogOpenSpy = vi.fn().mockReturnValue({ afterClosed: () => of(true) });
    createObjectUrlSpy = vi.fn().mockReturnValue('blob:mock-url-1');
    revokeObjectUrlSpy = vi.fn();
    Object.defineProperty(URL, 'createObjectURL', {
      value: createObjectUrlSpy,
      writable: true,
      configurable: true,
    });
    Object.defineProperty(URL, 'revokeObjectURL', {
      value: revokeObjectUrlSpy,
      writable: true,
      configurable: true,
    });

    notificationSpy = {
      success: vi.fn(),
      warning: vi.fn(),
      error: vi.fn(),
      info: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [DocumentoDetalleComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'es-PE' },
        { provide: NotificationService, useValue: notificationSpy },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { paramMap: convertToParamMap({ id: '10' }) },
          },
        },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: dialogOpenSpy } })
      .compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería mostrar detalle sin campos vacíos, cargar visor PDF y liberar Blob URL al destruir', () => {
    authService.setAuthenticatedUser(RESP_USER);

    const fixture = TestBed.createComponent(DocumentoDetalleComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10').flush(DOC_DETAIL);
    httpMock.expectOne('/api/documentos/10/versiones').flush([PDF_V2, PNG_V1]);
    fixture.detectChanges();

    const previewReq = httpMock.expectOne('/api/documentos/10/versiones/20/archivo?preview=true');
    previewReq.flush(new Blob(['%PDF'], { type: 'application/pdf' }));
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('DOC-CONT-2026-0010');
    expect(el.textContent).toContain('Comprobante Mensual');
    expect(el.textContent).toContain('F001-0100');
    expect(el.textContent).toContain('Permisos');
    // Campos vacíos ocultos
    expect(el.textContent).not.toContain('Proveedor');
    expect(el.textContent).not.toContain('Ubicación física');
    // Visor PDF montado con iframe
    expect(el.querySelector('iframe.tf-visor__frame')).toBeTruthy();

    // Cambiar vista a PNG v1 revoca el ObjectURL anterior y renderiza <img>
    fixture.componentInstance['onPreviewVersion'](PNG_V1);
    fixture.detectChanges();
    expect(revokeObjectUrlSpy).toHaveBeenCalledWith('blob:mock-url-1');

    httpMock
      .expectOne('/api/documentos/10/versiones/19/archivo?preview=true')
      .flush(new Blob(['png'], { type: 'image/png' }));
    fixture.detectChanges();
    expect(el.querySelector('img.tf-visor__image')).toBeTruthy();

    fixture.destroy();
    expect(revokeObjectUrlSpy).toHaveBeenCalledTimes(2);
  });

  it('debería editar metadatos mediante PUT, archivar y ocultar botones no permitidos', () => {
    authService.setAuthenticatedUser(RESP_USER);

    const fixture = TestBed.createComponent(DocumentoDetalleComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10').flush(DOC_DETAIL);
    httpMock.expectOne('/api/documentos/10/versiones').flush([DOCX_V1]);
    fixture.detectChanges();

    // DOCX no previsualizable no descarga blob automáticamente
    httpMock.expectNone('/api/documentos/10/versiones/18/archivo?preview=true');
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Vista previa no disponible para este formato');

    // Activar edición
    fixture.componentInstance['activarEdicion']();
    fixture.detectChanges();
    httpMock.expectOne('/api/categorias?soloActivas=true').flush(CATEGORIES);
    httpMock.expectOne('/api/etiquetas').flush([]);

    fixture.componentInstance['editForm'].patchValue({
      nombre: 'Comprobante Actualizado',
      descripcion: 'Nueva descripción',
    });
    fixture.componentInstance['guardarEdicion']();

    const putReq = httpMock.expectOne('/api/documentos/10');
    expect(putReq.request.method).toBe('PUT');
    putReq.flush({ ...DOC_DETAIL, nombre: 'Comprobante Actualizado', descripcion: 'Nueva descripción' });
    fixture.detectChanges();

    expect(notificationSpy.success).toHaveBeenCalledWith('Documento actualizado');
    expect(el.textContent).toContain('Comprobante Actualizado');

    // Archivar con confirmación
    fixture.componentInstance['toggleArchivado']();
    const archReq = httpMock.expectOne('/api/documentos/10/archivar');
    expect(archReq.request.method).toBe('PATCH');
    archReq.flush({ ...DOC_DETAIL, estado: 'ARCHIVADO' });
    fixture.detectChanges();

    expect(fixture.componentInstance['canEdit']()).toBe(false);
    expect(notificationSpy.success).toHaveBeenCalledWith('Documento archivado');
  });

  it('debería respetar restricciones de roles (ADMIN_TI en CONFIDENCIAL y EMPLEADO lectura)', () => {
    // ADMIN_TI consultando documento CONFIDENCIAL ajeno vía permiso de solo lectura -> sin Permisos/Editar/Archivar
    authService.setAuthenticatedUser(ADMIN_USER);

    const fixture = TestBed.createComponent(DocumentoDetalleComponent);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/documentos/10')
      .flush({ ...DOC_DETAIL, nivelConfidencialidad: 'CONFIDENCIAL' });
    httpMock.expectOne('/api/documentos/10/versiones').flush([DOCX_V1]);
    fixture.detectChanges();

    expect(fixture.componentInstance['canEdit']()).toBe(false);
    expect(fixture.componentInstance['canArchive']()).toBe(false);
    expect(fixture.componentInstance['canManagePermissions']()).toBe(false);

    // EMPLEADO tampoco debe ver Permisos ni Editar/Archivar sobre documento ajeno
    authService.setAuthenticatedUser(EMPLOYEE_USER);
    fixture.detectChanges();
    expect(fixture.componentInstance['canEdit']()).toBe(false);
    expect(fixture.componentInstance['canManagePermissions']()).toBe(false);

    // Descarga streaming segura
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    fixture.componentInstance['descargar'](DOCX_V1);
    const dlReq = httpMock.expectOne('/api/documentos/10/versiones/18/archivo?preview=false');
    dlReq.flush(new Blob(['docx'], { type: DOCX_V1.tipoMime }), {
      headers: new HttpHeaders({
        'Content-Disposition': 'attachment; filename="contrato.docx"',
      }),
    });
    expect(createObjectUrlSpy).toHaveBeenCalled();
    expect(revokeObjectUrlSpy).toHaveBeenCalled();
    clickSpy.mockRestore();
  });

  it('debería integrar la pestaña OCR de forma perezosa y cambiar desde Versiones', async () => {
    authService.setAuthenticatedUser(RESP_USER);

    const fixture = TestBed.createComponent(DocumentoDetalleComponent);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10').flush(DOC_DETAIL);
    httpMock.expectOne('/api/documentos/10/versiones').flush([PDF_V2, PNG_V1]);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/documentos/10/versiones/20/archivo?preview=true')
      .flush(new Blob(['%PDF'], { type: 'application/pdf' }));
    fixture.detectChanges();

    // Antes de abrir la pestaña OCR no se consulta /ocr
    httpMock.expectNone('/api/documentos/10/versiones/20/ocr');

    fixture.componentInstance['onOpenOcrVersion'](PDF_V2);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const ocrReq = httpMock.expectOne('/api/documentos/10/versiones/20/ocr');
    ocrReq.flush({
      id: 1,
      documentoId: 10,
      versionId: 20,
      estado: 'COMPLETADO',
      metodoExtraccion: 'TEXTO_NATIVO',
      textoExtraido: 'Contenido OCR integrado',
      textoCorregido: null,
      textoEfectivo: 'Contenido OCR integrado',
      idioma: 'spa',
      paginasProcesadas: 1,
      confianzaPromedio: null,
      mensajeError: null,
      intentos: 1,
      revisadoManualmente: false,
      revisadoPorUsername: null,
      revisadoEn: null,
      iniciadoEn: '2026-11-26T10:01:00',
      completadoEn: '2026-11-26T10:01:01',
    });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Contenido OCR integrado');
  });
});
