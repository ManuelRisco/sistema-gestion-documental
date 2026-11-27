import { registerLocaleData } from '@angular/common';
import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { DocumentoVersionResponse } from '../../../../../core/models';
import { NotificationService } from '../../../../../core/services/notification.service';
import { DocumentoVersionesComponent } from './documento-versiones.component';

registerLocaleData(localeEsPe);

const VERSION_2: DocumentoVersionResponse = {
  id: 20,
  numeroVersion: 2,
  nombreOriginal: 'v2.pdf',
  tipoMime: 'application/pdf',
  extension: 'pdf',
  tamanoBytes: 2048,
  sha256: 'abc',
  comentarioVersion: 'Versión actual',
  esActual: true,
  estadoAntivirus: 'LIMPIO',
  subidoPorUsername: 'resp.contabilidad',
  creadoEn: '2026-11-26T10:00:00',
};

const VERSION_1: DocumentoVersionResponse = {
  ...VERSION_2,
  id: 19,
  numeroVersion: 1,
  nombreOriginal: 'v1.pdf',
  esActual: false,
  comentarioVersion: null,
};

describe('DocumentoVersionesComponent', () => {
  let httpMock: HttpTestingController;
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
      imports: [DocumentoVersionesComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'es-PE' },
        { provide: NotificationService, useValue: notificationSpy },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: dialogOpenSpy } })
      .compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería renderizar historial de versiones, validar formato y subir nueva versión con progreso', () => {
    const fixture = TestBed.createComponent(DocumentoVersionesComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.componentRef.setInput('versiones', [VERSION_2, VERSION_1]);
    fixture.componentRef.setInput('canUploadNewVersion', true);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('v2');
    expect(el.textContent).toContain('Actual');
    expect(el.textContent).toContain('v1.pdf');

    const comp = fixture.componentInstance;
    let uploaded: DocumentoVersionResponse | undefined;
    comp.versionUploaded.subscribe((v) => (uploaded = v));

    comp['toggleUploadForm']();
    comp['asignarArchivo'](new File(['bad'], 'script.js', { type: 'text/javascript' }));
    expect(comp['fileError']()).toBe('Formato no permitido');

    comp['asignarArchivo'](new File(['%PDF'], 'v3.pdf', { type: 'application/pdf' }));
    comp['form'].patchValue({ comentarioVersion: 'Firma digital' });
    comp['subirVersion']();

    const req = httpMock.expectOne(
      '/api/documentos/10/versiones?confirmarDuplicado=false&comentarioVersion=Firma%20digital',
    );
    req.event({ type: HttpEventType.UploadProgress, loaded: 4, total: 8 });
    expect(comp['uploadProgress']()).toBe(50);

    const v3: DocumentoVersionResponse = { ...VERSION_2, id: 21, numeroVersion: 3, nombreOriginal: 'v3.pdf' };
    req.flush(v3);

    expect(uploaded?.numeroVersion).toBe(3);
    expect(notificationSpy.success).toHaveBeenCalledWith('Versión registrada');
  });

  it('debería confirmar duplicado SHA-256 ante HTTP 409 y permitir cancelar subida', () => {
    const fixture = TestBed.createComponent(DocumentoVersionesComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.componentRef.setInput('versiones', [VERSION_2]);
    fixture.componentRef.setInput('canUploadNewVersion', true);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['toggleUploadForm']();
    comp['asignarArchivo'](new File(['%PDF'], 'duplicado.pdf', { type: 'application/pdf' }));
    comp['subirVersion']();

    const req1 = httpMock.expectOne('/api/documentos/10/versiones?confirmarDuplicado=false');
    req1.flush(
      {
        status: 409,
        duplicadoDetectado: true,
        sha256: 'hash',
        cantidadCoincidencias: 1,
        documentosCoincidentesVisibles: ['DOC-CONT-2026-0001'],
      },
      { status: 409, statusText: 'Conflict' },
    );

    expect(dialogOpenSpy).toHaveBeenCalled();
    expect(dialogOpenSpy.mock.calls[0][1].data.title).toBe('Este archivo ya existe.');

    const req2 = httpMock.expectOne('/api/documentos/10/versiones?confirmarDuplicado=true');
    comp['cancelarSubida']();
    expect(req2.cancelled).toBe(true);
    expect(notificationSpy.warning).toHaveBeenCalledWith('Subida cancelada');
  });
});
