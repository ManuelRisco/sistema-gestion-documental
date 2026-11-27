import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AuthUserResponse } from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { NotificationService } from '../../../core/services/notification.service';
import { ForceChangePasswordComponent } from './force-change-password.component';

const USER_PENDING: AuthUserResponse = {
  id: 1,
  username: 'admin.ti',
  email: 'admin@tecnofilm.com.pe',
  nombres: 'Admin',
  apellidos: 'TI',
  departamentoId: 1,
  departamentoCodigo: 'SIS',
  departamentoNombre: 'Sistemas',
  roles: ['ADMIN_TI'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: true,
  ultimoAcceso: null,
};

describe('ForceChangePasswordComponent', () => {
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let router: Router;
  let notificationSpy: { success: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    notificationSpy = { success: vi.fn() };

    await TestBed.configureTestingModule({
      imports: [ForceChangePasswordComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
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
    authService.setAuthenticatedUser(USER_PENDING);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería validar la política corporativa completa y coincidencia de contraseñas', () => {
    const fixture = TestBed.createComponent(ForceChangePasswordComponent);
    fixture.detectChanges();

    const comp = fixture.componentInstance;

    // Débil (sin mayúscula ni carácter especial, corta)
    comp['form'].setValue({
      passwordActual: 'AdminTI#2026!',
      passwordNueva: 'abc123',
      confirmarPassword: 'abc123',
    });
    expect(comp['form'].invalid).toBe(true);
    expect(comp['policyChecks']().allValid).toBe(false);

    // Válida pero no coincide confirmación
    comp['form'].setValue({
      passwordActual: 'AdminTI#2026!',
      passwordNueva: 'NuevaClave#2026',
      confirmarPassword: 'OtraClave#2026',
    });
    expect(comp['form'].hasError('passwordMismatch')).toBe(true);
    expect(comp['form'].invalid).toBe(true);

    // Igual a contraseña actual
    comp['form'].setValue({
      passwordActual: 'AdminTI#2026!',
      passwordNueva: 'AdminTI#2026!',
      confirmarPassword: 'AdminTI#2026!',
    });
    expect(comp['form'].hasError('sameAsCurrentPassword')).toBe(true);
    expect(comp['form'].invalid).toBe(true);

    // Cumple toda la política
    comp['form'].setValue({
      passwordActual: 'AdminTI#2026!',
      passwordNueva: 'Tecnofilm#2027',
      confirmarPassword: 'Tecnofilm#2027',
    });
    expect(comp['policyChecks']().allValid).toBe(true);
    expect(comp['form'].valid).toBe(true);
  });

  it('debería enviar POST /api/auth/change-password, recargar /api/auth/me y navegar a /dashboard', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(ForceChangePasswordComponent);
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    comp['form'].setValue({
      passwordActual: 'AdminTI#2026!',
      passwordNueva: 'Tecnofilm#2027',
      confirmarPassword: 'Tecnofilm#2027',
    });
    comp['onSubmit']();

    const changeReq = httpMock.expectOne('/api/auth/change-password');
    expect(changeReq.request.method).toBe('POST');
    expect(changeReq.request.body).toEqual({
      passwordActual: 'AdminTI#2026!',
      passwordNueva: 'Tecnofilm#2027',
    });
    changeReq.flush(null, { status: 204, statusText: 'No Content' });

    const meReq = httpMock.expectOne('/api/auth/me');
    meReq.flush({ ...USER_PENDING, requiereCambioPassword: false });

    expect(authService.requiresPasswordChange()).toBe(false);
    expect(notificationSpy.success).toHaveBeenCalled();
    expect(navSpy).toHaveBeenCalledWith(['/dashboard']);
  });
});
