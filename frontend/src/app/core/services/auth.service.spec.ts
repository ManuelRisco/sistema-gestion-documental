import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { vi } from 'vitest';
import { AuthUserResponse, CsrfTokenResponse } from '../models';
import { AuthService } from './auth.service';

const MOCK_CSRF: CsrfTokenResponse = {
  headerName: 'X-XSRF-TOKEN',
  parameterName: '_csrf',
  token: 'csrf-token-prueba',
};

const MOCK_ADMIN: AuthUserResponse = {
  id: 1,
  username: 'admin.ti',
  email: 'admin.ti@tecnofilm.com.pe',
  nombres: 'Administrador',
  apellidos: 'TI',
  departamentoId: 1,
  departamentoCodigo: 'SIS',
  departamentoNombre: 'Sistemas',
  roles: ['ADMIN_TI'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: '2026-11-26T10:00:00',
};

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    });
    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería inicializar el token CSRF mediante GET /api/auth/csrf', async () => {
    const promise = firstValueFrom(service.initCsrf());
    const req = httpMock.expectOne('/api/auth/csrf');
    expect(req.request.method).toBe('GET');
    req.flush(MOCK_CSRF);

    const res = await promise;
    expect(res.token).toBe('csrf-token-prueba');
    expect(service.csrfToken()).toBe('csrf-token-prueba');
  });

  it('debería restaurar la sesión existente al inicializar (CSRF -> /me)', async () => {
    const initPromise = firstValueFrom(service.initializeSession());

    const csrfReq = httpMock.expectOne('/api/auth/csrf');
    csrfReq.flush(MOCK_CSRF);

    const meReq = httpMock.expectOne('/api/auth/me');
    meReq.flush(MOCK_ADMIN);

    const user = await initPromise;
    expect(user?.username).toBe('admin.ti');
    expect(service.initialized()).toBe(true);
    expect(service.isAuthenticated()).toBe(true);
    expect(service.sessionStatus()).toBe('authenticated');
    expect(service.connectionError()).toBeNull();
    expect(service.department()?.nombre).toBe('Sistemas');
    expect(service.roles()).toEqual(['ADMIN_TI']);
  });

  it('debería establecer estado anónimo si /api/auth/me responde 401', async () => {
    const initPromise = firstValueFrom(service.initializeSession());

    httpMock.expectOne('/api/auth/csrf').flush(MOCK_CSRF);
    httpMock
      .expectOne('/api/auth/me')
      .flush(
        { status: 401, message: 'No autenticado' },
        { status: 401, statusText: 'Unauthorized' },
      );

    const user = await initPromise;
    expect(user).toBeNull();
    expect(service.initialized()).toBe(true);
    expect(service.isAuthenticated()).toBe(false);
    expect(service.sessionStatus()).toBe('unauthenticated');
    expect(service.connectionError()).toBeNull();
  });

  it('debería distinguir un error de conexión de una sesión anónima al inicializar', async () => {
    const initPromise = firstValueFrom(service.initializeSession());

    httpMock
      .expectOne('/api/auth/csrf')
      .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown Error' });

    const user = await initPromise;
    expect(user).toBeNull();
    expect(service.initialized()).toBe(true);
    expect(service.isAuthenticated()).toBe(false);
    expect(service.sessionStatus()).toBe('connection_error');
    expect(service.connectionError()).toContain('No se pudo establecer conexión');
  });

  it('debería iniciar sesión ejecutando primero CSRF y luego POST /api/auth/login', async () => {
    const loginPromise = firstValueFrom(
      service.login({ username: 'admin.ti', password: 'PasswordSeguro#1' }),
    );

    const csrfReq = httpMock.expectOne('/api/auth/csrf');
    csrfReq.flush(MOCK_CSRF);

    const loginReq = httpMock.expectOne('/api/auth/login');
    expect(loginReq.request.method).toBe('POST');
    expect(loginReq.request.body).toEqual({
      username: 'admin.ti',
      password: 'PasswordSeguro#1',
    });
    loginReq.flush(MOCK_ADMIN);

    const logged = await loginPromise;
    expect(logged.username).toBe('admin.ti');
    expect(service.isAuthenticated()).toBe(true);
    expect(service.canUploadDocuments()).toBe(true);
  });

  it('debería propagar el error 401 cuando el login falla sin autenticar al usuario', async () => {
    const loginPromise = firstValueFrom(
      service.login({ username: 'admin.ti', password: 'Incorrecta' }),
    ).catch((err) => err);

    httpMock.expectOne('/api/auth/csrf').flush(MOCK_CSRF);
    httpMock
      .expectOne('/api/auth/login')
      .flush(
        { status: 401, message: 'Credenciales inválidas o cuenta no disponible' },
        { status: 401, statusText: 'Unauthorized' },
      );

    const err = await loginPromise;
    expect(err.status).toBe(401);
    expect(service.isAuthenticated()).toBe(false);
  });

  it('debería cambiar contraseña y recargar GET /api/auth/me para actualizar requiereCambioPassword', async () => {
    service.setAuthenticatedUser({ ...MOCK_ADMIN, requiereCambioPassword: true });
    expect(service.requiresPasswordChange()).toBe(true);

    const changePromise = firstValueFrom(
      service.changePassword({
        passwordActual: 'AdminTI#2026!',
        passwordNueva: 'AdminTI#2027!',
      }),
    );

    const changeReq = httpMock.expectOne('/api/auth/change-password');
    expect(changeReq.request.method).toBe('POST');
    changeReq.flush(null, { status: 204, statusText: 'No Content' });

    const meReq = httpMock.expectOne('/api/auth/me');
    meReq.flush({ ...MOCK_ADMIN, requiereCambioPassword: false });

    const updated = await changePromise;
    expect(updated.requiereCambioPassword).toBe(false);
    expect(service.requiresPasswordChange()).toBe(false);
  });

  it('debería cerrar sesión con POST /api/auth/logout, limpiar estado local y navegar a /login', async () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    service.setAuthenticatedUser(MOCK_ADMIN);

    const logoutPromise = firstValueFrom(service.logout());
    const logoutReq = httpMock.expectOne('/api/auth/logout');
    expect(logoutReq.request.method).toBe('POST');
    logoutReq.flush(null, { status: 204, statusText: 'No Content' });

    await logoutPromise;

    // Tras finalizar logout, AuthService refresca CSRF silenciosamente
    const csrfReq = httpMock.expectOne('/api/auth/csrf');
    csrfReq.flush(MOCK_CSRF);

    expect(service.isAuthenticated()).toBe(false);
    expect(service.user()).toBeNull();
    expect(navSpy).toHaveBeenCalledWith(['/login']);
  });
});
