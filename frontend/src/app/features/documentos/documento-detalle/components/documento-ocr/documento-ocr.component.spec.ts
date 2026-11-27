import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { DocumentoVersionResponse, OcrResultadoResponse } from '../../../../../core/models';
import { NotificationService } from '../../../../../core/services/notification.service';
import { DocumentoOcrComponent } from './documento-ocr.component';

registerLocaleData(localeEsPe);

const VERSION_2: DocumentoVersionResponse = {
  id: 20,
  numeroVersion: 2,
  nombreOriginal: 'factura-v2.pdf',
  tipoMime: 'application/pdf',
  extension: 'pdf',
  tamanoBytes: 2048,
  sha256: 'hash-v2',
  comentarioVersion: null,
  esActual: true,
  estadoAntivirus: 'LIMPIO',
  subidoPorUsername: 'resp.contabilidad',
  creadoEn: '2026-11-26T10:00:00',
};

const OCR_COMPLETADO: OcrResultadoResponse = {
  id: 5,
  documentoId: 10,
  versionId: 20,
  estado: 'COMPLETADO',
  metodoExtraccion: 'OCR_TESSERACT',
  textoExtraido: 'Texto original reconocido',
  textoCorregido: null,
  textoEfectivo: 'Texto original reconocido',
  idioma: 'spa',
  paginasProcesadas: 2,
  confianzaPromedio: 91.5,
  mensajeError: null,
  intentos: 1,
  revisadoManualmente: false,
  revisadoPorUsername: null,
  revisadoEn: null,
  iniciadoEn: '2026-11-26T10:01:00',
  completadoEn: '2026-11-26T10:01:05',
};

describe('DocumentoOcrComponent', () => {
  let httpMock: HttpTestingController;
  let notificationSpy: {
    success: ReturnType<typeof vi.fn>;
    warning: ReturnType<typeof vi.fn>;
    error: ReturnType<typeof vi.fn>;
    info: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    notificationSpy = {
      success: vi.fn(),
      warning: vi.fn(),
      error: vi.fn(),
      info: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [DocumentoOcrComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'es-PE' },
        { provide: NotificationService, useValue: notificationSpy },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    httpMock.verify();
  });

  it('debería mostrar estado OCR, texto extraído y guardar corrección manual preservando texto original', () => {
    const fixture = TestBed.createComponent(DocumentoOcrComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.componentRef.setInput('versiones', [VERSION_2]);
    fixture.componentRef.setInput('selectedVersionId', 20);
    fixture.componentRef.setInput('canEdit', true);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10/versiones/20/ocr').flush(OCR_COMPLETADO);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('COMPLETADO');
    expect(el.textContent).toContain('OCR Tesseract');
    expect(el.textContent).toContain('Texto original reconocido');

    const comp = fixture.componentInstance;
    comp['iniciarCorreccion']();
    fixture.detectChanges();

    comp['editForm'].patchValue({ textoCorregido: 'Texto corregido F001-9988' });
    comp['guardarCorreccion']();

    const putReq = httpMock.expectOne('/api/documentos/10/versiones/20/ocr/correccion');
    expect(putReq.request.method).toBe('PUT');
    expect(putReq.request.body).toEqual({ textoCorregido: 'Texto corregido F001-9988' });

    putReq.flush({
      ...OCR_COMPLETADO,
      textoExtraido: 'Texto original reconocido',
      textoCorregido: 'Texto corregido F001-9988',
      textoEfectivo: 'Texto corregido F001-9988',
      revisadoManualmente: true,
      revisadoPorUsername: 'resp.contabilidad',
      revisadoEn: '2026-11-26T10:05:00',
    });
    fixture.detectChanges();

    expect(notificationSpy.success).toHaveBeenCalledWith('Corrección guardada');
    expect(el.textContent).toContain('Texto corregido F001-9988');
    expect(el.textContent).toContain('Texto original reconocido');
  });

  it('debería reprocesar OCR con polling controlado y detenerlo al completarse o destruirse', () => {
    vi.useFakeTimers();

    const fixture = TestBed.createComponent(DocumentoOcrComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.componentRef.setInput('versiones', [VERSION_2]);
    fixture.componentRef.setInput('selectedVersionId', 20);
    fixture.componentRef.setInput('canEdit', true);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10/versiones/20/ocr').flush({
      ...OCR_COMPLETADO,
      estado: 'ERROR',
      mensajeError: 'Archivo ilegible',
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Archivo ilegible');

    const comp = fixture.componentInstance;
    comp['reprocesar']();
    const postReq = httpMock.expectOne('/api/documentos/10/versiones/20/ocr/reprocesar');
    expect(postReq.request.method).toBe('POST');
    postReq.flush({
      ...OCR_COMPLETADO,
      estado: 'PENDIENTE',
      mensajeError: null,
    });
    fixture.detectChanges();

    expect(notificationSpy.success).toHaveBeenCalledWith('Reprocesamiento solicitado');
    expect(comp['isProcessingActive']()).toBe(true);

    // No debe lanzar un segundo reproceso mientras está PENDIENTE o PROCESANDO
    comp['reprocesar']();
    httpMock.expectNone('/api/documentos/10/versiones/20/ocr/reprocesar');

    // Avanza primer intervalo de 3 segundos -> pasa a PROCESANDO
    vi.advanceTimersByTime(3000);
    const poll1 = httpMock.expectOne('/api/documentos/10/versiones/20/ocr');
    poll1.flush({ ...OCR_COMPLETADO, estado: 'PROCESANDO' });
    fixture.detectChanges();

    // Segundo intervalo -> pasa a COMPLETADO y detiene polling
    vi.advanceTimersByTime(3000);
    const poll2 = httpMock.expectOne('/api/documentos/10/versiones/20/ocr');
    poll2.flush(OCR_COMPLETADO);
    fixture.detectChanges();

    expect(comp['isProcessingActive']()).toBe(false);

    vi.advanceTimersByTime(9000);
    httpMock.expectNone('/api/documentos/10/versiones/20/ocr');

    fixture.destroy();
  });

  it('debería detener el polling al destruir el componente y ocultar edición si canEdit es false', () => {
    vi.useFakeTimers();

    const fixture = TestBed.createComponent(DocumentoOcrComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.componentRef.setInput('versiones', [VERSION_2]);
    fixture.componentRef.setInput('selectedVersionId', 20);
    fixture.componentRef.setInput('canEdit', false);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10/versiones/20/ocr').flush({
      ...OCR_COMPLETADO,
      estado: 'PROCESANDO',
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).not.toContain('Reprocesar');
    expect(el.textContent).not.toContain('Corregir texto');

    fixture.destroy();
    vi.advanceTimersByTime(6000);
    httpMock.expectNone('/api/documentos/10/versiones/20/ocr');
  });

  it('debería manejar errores HTTP al consultar OCR sin bloquear la vista', () => {
    const fixture = TestBed.createComponent(DocumentoOcrComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.detectChanges();

    httpMock
      .expectOne('/api/documentos/10/ocr')
      .flush({ message: 'Sin permiso' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Sin autorización para consultar el resultado OCR.');
  });
});
