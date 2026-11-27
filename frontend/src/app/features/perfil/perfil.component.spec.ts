import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeEsPe from '@angular/common/locales/es-PE';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AuthUserResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { NotificationService } from '../../core/services/notification.service';
import { PerfilComponent } from './perfil.component';

registerLocaleData(localeEsPe);

const USER_PROFILE: AuthUserResponse = {
  id: 5,
  username: 'lucia.rojas',
  email: 'lucia.rojas@tecnofilm.com.pe',
  nombres: 'Lucía',
  apellidos: 'Rojas',
  departamentoId: 3,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
  roles: ['EMPLEADO', 'RESPONSABLE_AREA'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: '2026-11-26T14:20:00',
};

describe('PerfilComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let router: Router;
  let notificationSpy: { success: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    notificationSpy = { success: vi.fn() };

    await TestBed.configureTestingModule({
      imports: [PerfilComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: LOCALE_ID, useValue: 'es-PE' },
        {
          provide: NotificationService,
          useValue: {
            ...notificationSpy,
            warning: vi.fn(),
            error: vi.fn(),
            info: vi.fn(),
          },
        },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería consultar GET /api/auth/me, mostrar datos en solo lectura y ocultar secretos', () => {
    const fixture = TestBed.createComponent(PerfilComponent);
    fixture.detectChanges();

    const meReq = httpMock.expectOne('/api/auth/me');
    expect(meReq.request.method).toBe('GET');
    meReq.flush(USER_PROFILE);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    const text = el.textContent ?? '';
    expect(text).toContain('Lucía Rojas');
    expect(text).toContain('lucia.rojas');
    expect(text).toContain('lucia.rojas@tecnofilm.com.pe');
    expect(text).toContain('Ventas (VEN)');
    expect(text).toContain('Empleado, Responsable de área');
    expect(text).toContain('Activa');
    expect(text).not.toContain('passwordHash');

    // No deben existir inputs para editar nombre, departamento o roles
    const editableInputs = Array.from(el.querySelectorAll('input')).map((i) =>
      i.getAttribute('formControlName'),
    );
    expect(editableInputs).toEqual(['passwordActual', 'passwordNueva', 'confirmarPassword']);
  });

  it('debería validar la política corporativa, coincidencia y diferencia con la clave actual', () => {
    const fixture = TestBed.createComponent(PerfilComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/auth/me').flush(USER_PROFILE);
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // Contraseña débil
    comp['form'].setValue({
      passwordActual: 'ClaveActual#2026',
      passwordNueva: 'debil1',
      confirmarPassword: 'debil1',
    });
    expect(comp['form'].invalid).toBe(true);
    expect(comp['policyChecks']().allValid).toBe(false);

    // No coincide confirmación
    comp['form'].setValue({
      passwordActual: 'ClaveActual#2026',
      passwordNueva: 'ClaveNueva#2027',
      confirmarPassword: 'OtraClave#2027',
    });
    expect(comp['form'].hasError('passwordMismatch')).toBe(true);
    expect(comp['form'].invalid).toBe(true);

    // Igual a la contraseña actual
    comp['form'].setValue({
      passwordActual: 'ClaveActual#2026',
      passwordNueva: 'ClaveActual#2026',
      confirmarPassword: 'ClaveActual#2026',
    });
    expect(comp['form'].hasError('sameAsCurrentPassword')).toBe(true);
    expect(comp['form'].invalid).toBe(true);

    // Válida
    comp['form'].setValue({
      passwordActual: 'ClaveActual#2026',
      passwordNueva: 'ClaveNueva#2027',
      confirmarPassword: 'ClaveNueva#2027',
    });
    expect(comp['policyChecks']().allValid).toBe(true);
    expect(comp['form'].valid).toBe(true);
  });

  it('debería enviar POST /api/auth/change-password, mantener sesión activa y resetear el formulario', () => {
    const fixture = TestBed.createComponent(PerfilComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/auth/me').flush(USER_PROFILE);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['form'].setValue({
      passwordActual: 'ClaveActual#2026',
      passwordNueva: 'ClaveNueva#2027',
      confirmarPassword: 'ClaveNueva#2027',
    });
    fixture.detectChanges();

    const submitBtn = fixture.nativeElement.querySelector('button[type="submit"]') as HTMLButtonElement;
    submitBtn.click();

    const changeReq = httpMock.expectOne('/api/auth/change-password');
    expect(changeReq.request.method).toBe('POST');
    expect(changeReq.request.body).toEqual({
      passwordActual: 'ClaveActual#2026',
      passwordNueva: 'ClaveNueva#2027',
    });
    changeReq.flush(null, { status: 204, statusText: 'No Content' });

    const refreshMeReq = httpMock.expectOne('/api/auth/me');
    refreshMeReq.flush(USER_PROFILE);
    fixture.detectChanges();

    expect(authService.isAuthenticated()).toBe(true);
    expect(authService.user()?.username).toBe('lucia.rojas');
    expect(notificationSpy.success).toHaveBeenCalledWith('Contraseña actualizada.');
    expect(comp['form'].getRawValue()).toEqual({
      passwordActual: '',
      passwordNueva: '',
      confirmarPassword: '',
    });
  });

  it('debería manejar errores HTTP al cargar perfil y al cambiar contraseña', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(PerfilComponent);
    fixture.detectChanges();

    // Error inicial 500 -> permite reintentar
    httpMock
      .expectOne('/api/auth/me')
      .flush({ message: 'Error temporal del servidor' }, { status: 500, statusText: 'Error' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Error temporal del servidor');

    // Reintentar -> carga correctamente
    compRetry(fixture.nativeElement);
    httpMock.expectOne('/api/auth/me').flush(USER_PROFILE);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['form'].setValue({
      passwordActual: 'Erronea#2026',
      passwordNueva: 'ClaveNueva#2027',
      confirmarPassword: 'ClaveNueva#2027',
    });
    fixture.detectChanges();

    const submitBtn = fixture.nativeElement.querySelector('button[type="submit"]') as HTMLButtonElement;
    submitBtn.click();

    httpMock
      .expectOne('/api/auth/change-password')
      .flush({ message: 'La contraseña actual es incorrecta' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('La contraseña actual es incorrecta');
    expect(authService.isAuthenticated()).toBe(true);

    // Si reload de /api/auth/me responde 401 -> limpia estado y navega a /login
    comp['cargarPerfil']();
    httpMock.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(authService.isAuthenticated()).toBe(false);
    expect(navSpy).toHaveBeenCalledWith(['/login']);
  });
});

function compRetry(el: HTMLElement): void {
  const btn = Array.from(el.querySelectorAll('button')).find((b) =>
    b.textContent?.includes('Reintentar'),
  );
  btn?.click();
}
