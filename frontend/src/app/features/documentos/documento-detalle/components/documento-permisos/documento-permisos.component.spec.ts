import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { vi } from 'vitest';
import {
  AuthUserResponse,
  DepartamentoResponse,
  DocumentoPermisoResponse,
  UsuarioDestinatarioResponse,
} from '../../../../../core/models';
import { AuthService } from '../../../../../core/services/auth.service';
import { NotificationService } from '../../../../../core/services/notification.service';
import { DocumentoPermisosComponent } from './documento-permisos.component';

registerLocaleData(localeEsPe);

const MOCK_USERS: UsuarioDestinatarioResponse[] = [
  { id: 3, username: 'emp.ventas', nombreCompleto: 'Luis Salazar', departamentoNombre: 'Ventas' },
];

const MOCK_DEPTS: DepartamentoResponse[] = [
  {
    id: 5,
    codigo: 'VEN',
    nombre: 'Ventas',
    descripcion: null,
    activo: true,
    creadoEn: '2026-01-01T00:00:00',
    actualizadoEn: '2026-01-01T00:00:00',
  },
];

const MOCK_PERMISO: DocumentoPermisoResponse = {
  id: 50,
  documentoId: 10,
  usuarioId: 3,
  username: 'emp.ventas',
  departamentoId: null,
  departamentoNombre: null,
  puedeVer: true,
  puedeDescargar: true,
  puedeEditar: false,
  motivo: 'Auditoría interna',
  otorgadoPorUsername: 'resp.contabilidad',
  expiraEn: null,
  activo: true,
  creadoEn: '2026-11-26T10:00:00',
};

describe('DocumentoPermisosComponent', () => {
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
      imports: [DocumentoPermisosComponent],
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

  it('debería listar permisos, respetar XOR usuario/departamento, otorgar y revocar', () => {
    const fixture = TestBed.createComponent(DocumentoPermisosComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/10/permisos').flush([MOCK_PERMISO]);
    httpMock.expectOne('/api/documentos/10/permisos/destinatarios-usuarios').flush(MOCK_USERS);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(MOCK_DEPTS);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('@emp.ventas');

    const comp = fixture.componentInstance;

    // Seleccionar usuario y luego cambiar a departamento limpia usuarioId (XOR estricto)
    comp['form'].patchValue({ usuarioId: 3 });
    comp['form'].controls.tipoDestinatario.setValue('DEPARTAMENTO');
    expect(comp['form'].controls.usuarioId.value).toBeNull();

    comp['form'].patchValue({ departamentoId: 5, puedeEditar: true });
    comp['otorgar']();

    const postReq = httpMock.expectOne('/api/documentos/10/permisos');
    expect(postReq.request.method).toBe('POST');
    expect(postReq.request.body).toEqual({
      usuarioId: null,
      departamentoId: 5,
      puedeVer: true,
      puedeDescargar: true,
      puedeEditar: true,
      motivo: null,
      expiraEn: null,
    });
    const newPermiso: DocumentoPermisoResponse = {
      ...MOCK_PERMISO,
      id: 51,
      usuarioId: null,
      username: null,
      departamentoId: 5,
      departamentoNombre: 'Ventas',
      puedeEditar: true,
    };
    postReq.flush(newPermiso);

    httpMock.expectOne('/api/documentos/10/permisos').flush([newPermiso, MOCK_PERMISO]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Ventas');
    expect(notificationSpy.success).toHaveBeenCalledWith('Permiso otorgado');

    // Editar permiso ingresado ahí mismo (PUT)
    comp['iniciarEdicion'](newPermiso);
    expect(comp['editingPermisoId']()).toBe(51);
    expect(comp['form'].controls.tipoDestinatario.value).toBe('DEPARTAMENTO');
    expect(comp['form'].controls.departamentoId.value).toBe(5);

    comp['form'].patchValue({ puedeDescargar: false, motivo: 'Solo lectura' });
    comp['otorgar']();

    const putReq = httpMock.expectOne('/api/documentos/10/permisos/51');
    expect(putReq.request.method).toBe('PUT');
    expect(putReq.request.body).toEqual({
      usuarioId: null,
      departamentoId: 5,
      puedeVer: true,
      puedeDescargar: false,
      puedeEditar: true,
      motivo: 'Solo lectura',
      expiraEn: null,
    });
    const updatedPermiso: DocumentoPermisoResponse = {
      ...newPermiso,
      puedeDescargar: false,
      motivo: 'Solo lectura',
    };
    putReq.flush(updatedPermiso);
    httpMock.expectOne('/api/documentos/10/permisos').flush([updatedPermiso, MOCK_PERMISO]);
    fixture.detectChanges();
    expect(notificationSpy.success).toHaveBeenCalledWith('Permiso actualizado');
    expect(comp['editingPermisoId']()).toBeNull();

    // Revocar permiso con confirmación
    comp['revocar'](MOCK_PERMISO);
    const delReq = httpMock.expectOne('/api/documentos/10/permisos/50');
    expect(delReq.request.method).toBe('DELETE');
    delReq.flush(null, { status: 204, statusText: 'No Content' });
    expect(notificationSpy.success).toHaveBeenCalledWith('Permiso revocado');
  });

  it('debería operar en modo borrador para /documentos/nuevo y permitir edición y eliminación ahí mismo', () => {
    const fixture = TestBed.createComponent(DocumentoPermisosComponent);
    const emitted: Array<unknown[]> = [];
    fixture.componentInstance.permisosDraftChange.subscribe((items) => emitted.push(items));
    fixture.detectChanges();

    httpMock.expectOne('/api/documentos/permisos/destinatarios-usuarios').flush(MOCK_USERS);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(MOCK_DEPTS);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp['isDraftMode']()).toBe(true);

    // Agregar permiso borrador para usuario
    comp['form'].patchValue({
      usuarioId: 3,
      puedeVer: true,
      puedeDescargar: false,
      puedeEditar: false,
      motivo: 'Revisión inicial',
    });
    comp['otorgar']();
    fixture.detectChanges();

    expect(comp['permisos']().length).toBe(1);
    expect(emitted.at(-1)).toEqual([
      {
        usuarioId: 3,
        departamentoId: null,
        puedeVer: true,
        puedeDescargar: false,
        puedeEditar: false,
        motivo: 'Revisión inicial',
        expiraEn: null,
      },
    ]);

    // Editar permiso ingresado ahí mismo cambiando destinatario a departamento
    const draftRow = comp['permisos']()[0];
    comp['iniciarEdicion'](draftRow);
    expect(comp['editingPermisoId']()).toBe(draftRow.id);
    comp['form'].controls.tipoDestinatario.setValue('DEPARTAMENTO');
    comp['form'].patchValue({
      departamentoId: 5,
      puedeDescargar: true,
      puedeEditar: true,
      motivo: 'Acceso al área',
    });
    comp['otorgar']();
    fixture.detectChanges();

    expect(comp['editingPermisoId']()).toBeNull();
    expect(comp['permisos']().length).toBe(1);
    expect(comp['permisos']()[0].departamentoNombre).toBe('Ventas');
    expect(emitted.at(-1)).toEqual([
      {
        usuarioId: null,
        departamentoId: 5,
        puedeVer: true,
        puedeDescargar: true,
        puedeEditar: true,
        motivo: 'Acceso al área',
        expiraEn: null,
      },
    ]);

    // Quitar permiso borrador sin modal
    comp['revocar'](comp['permisos']()[0]);
    expect(dialogOpenSpy).not.toHaveBeenCalled();
    expect(comp['permisos']().length).toBe(0);
    expect(emitted.at(-1)).toEqual([]);
  });

  it('debería ocultar al usuario actual del selector y proteger filas del creador y propias', () => {
    const authService = TestBed.inject(AuthService);
    const currentUser: AuthUserResponse = {
      id: 2,
      username: 'resp.contabilidad',
      email: 'resp.contabilidad@tecnofilm.com',
      nombres: 'Ana',
      apellidos: 'Gómez',
      departamentoId: 4,
      departamentoCodigo: 'CONT',
      departamentoNombre: 'Contabilidad',
      roles: ['RESPONSABLE_AREA'],
      puedeSubirDocumentos: true,
      requiereCambioPassword: false,
      ultimoAcceso: null,
    };
    authService.setAuthenticatedUser(currentUser);

    const fixture = TestBed.createComponent(DocumentoPermisosComponent);
    fixture.componentRef.setInput('documentoId', 10);
    fixture.componentRef.setInput('registradoPorId', 1);
    fixture.componentRef.setInput('nivelConfidencialidad', 'RESTRINGIDO');
    fixture.detectChanges();

    const permisoCreador: DocumentoPermisoResponse = {
      ...MOCK_PERMISO,
      id: 60,
      usuarioId: 1,
      username: 'admin.ti',
      puedeEditar: true,
    };
    const permisoPropio: DocumentoPermisoResponse = {
      ...MOCK_PERMISO,
      id: 61,
      usuarioId: 2,
      username: 'resp.contabilidad',
      puedeEditar: true,
    };

    httpMock
      .expectOne('/api/documentos/10/permisos')
      .flush([permisoCreador, permisoPropio, MOCK_PERMISO]);
    httpMock.expectOne('/api/documentos/10/permisos/destinatarios-usuarios').flush([
      {
        id: 2,
        username: 'resp.contabilidad',
        nombreCompleto: 'Ana Gómez',
        departamentoNombre: 'Contabilidad',
      },
      MOCK_USERS[0],
    ]);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(MOCK_DEPTS);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    const el = fixture.nativeElement as HTMLElement;

    expect(comp['usuariosDisponibles']().map((u) => u.id)).toEqual([3]);
    expect(el.textContent).toContain('Creador');
    expect(el.textContent).toContain('Propio');

    const actionButtons = Array.from(el.querySelectorAll('td.tf-permisos-actions button')).map((btn) =>
      btn.textContent?.trim(),
    );
    expect(actionButtons).toEqual(['Editar', 'Revocar']);

    comp['iniciarEdicion'](permisoCreador);
    comp['iniciarEdicion'](permisoPropio);
    expect(comp['editingPermisoId']()).toBeNull();

    comp['revocar'](permisoCreador);
    comp['revocar'](permisoPropio);
    expect(dialogOpenSpy).not.toHaveBeenCalled();

    // Modo borrador tampoco permite agregarse a sí mismo aunque llegue en el catálogo
    const draftFixture = TestBed.createComponent(DocumentoPermisosComponent);
    draftFixture.detectChanges();
    httpMock.expectOne('/api/documentos/permisos/destinatarios-usuarios').flush([
      {
        id: 2,
        username: 'resp.contabilidad',
        nombreCompleto: 'Ana Gómez',
        departamentoNombre: 'Contabilidad',
      },
      MOCK_USERS[0],
    ]);
    httpMock.expectOne('/api/departamentos?soloActivos=true').flush(MOCK_DEPTS);

    const draftComp = draftFixture.componentInstance;
    expect(draftComp['usuariosDisponibles']().map((u) => u.id)).toEqual([3]);
    draftComp['form'].patchValue({ usuarioId: 2 });
    draftComp['otorgar']();
    expect(notificationSpy.warning).toHaveBeenCalledWith('No puedes asignarte permisos a ti mismo');
    expect(draftComp['permisos']().length).toBe(0);
  });
});
