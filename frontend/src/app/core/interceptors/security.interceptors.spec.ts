import {
  HttpClient,
  HttpContext,
  provideHttpClient,
  withInterceptors,
  withNoXsrfProtection,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { vi } from 'vitest';
import { AuthUserResponse } from '../models';
import { AuthService } from '../services/auth.service';
import { NotificationService } from '../services/notification.service';
import { credentialsInterceptor } from './credentials.interceptor';
import { csrfInterceptor } from './csrf.interceptor';
import { SKIP_ERROR_TOAST } from './http-context.tokens';
import { httpErrorInterceptor } from './http-error.interceptor';

const MOCK_USER: AuthUserResponse = {
  id: 2,
  username: 'resp.contabilidad',
  email: 'contabilidad@tecnofilm.com.pe',
  nombres: 'Responsable',
  apellidos: 'Contabilidad',
  departamentoId: 2,
  departamentoCodigo: 'CONT',
  departamentoNombre: 'Contabilidad',
  roles: ['RESPONSABLE_AREA'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

describe('Interceptores de seguridad', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let authService: AuthService;
  let router: Router;
  let notificationSpy: {
    success: ReturnType<typeof vi.fn>;
    warning: ReturnType<typeof vi.fn>;
    error: ReturnType<typeof vi.fn>;
    info: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
    notificationSpy = {
      success: vi.fn(),
      warning: vi.fn(),
      error: vi.fn(),
      info: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(
          withNoXsrfProtection(),
          withInterceptors([
            credentialsInterceptor,
            csrfInterceptor,
            httpErrorInterceptor,
          ]),
        ),
        provideHttpClientTesting(),
        { provide: NotificationService, useValue: notificationSpy },
      ],
    });

    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    authService = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  it('debería agregar withCredentials solo en peticiones hacia /api', () => {
    http.get('/api/documentos').subscribe();
    const apiReq = httpMock.expectOne('/api/documentos');
    expect(apiReq.request.withCredentials).toBe(true);
    apiReq.flush({});

    http.get('/assets/logo.svg').subscribe();
    const assetReq = httpMock.expectOne('/assets/logo.svg');
    expect(assetReq.request.withCredentials).toBe(false);
    assetReq.flush('');
  });

  it('debería enviar X-XSRF-TOKEN en POST /api/auth/login y POST /api/auth/logout usando cookie XSRF-TOKEN y sin añadirlo en GET', () => {
    document.cookie = 'XSRF-TOKEN=cookie-xsrf-123; path=/';

    http.get('/api/documentos').subscribe();
    const getReq = httpMock.expectOne('/api/documentos');
    expect(getReq.request.headers.has('X-XSRF-TOKEN')).toBe(false);
    getReq.flush({});

    http.post('/api/auth/login', { username: 'u', password: 'p' }).subscribe();
    const loginReq = httpMock.expectOne('/api/auth/login');
    expect(loginReq.request.headers.get('X-XSRF-TOKEN')).toBe('cookie-xsrf-123');
    expect(loginReq.request.withCredentials).toBe(true);
    loginReq.flush(MOCK_USER);

    http.post('/api/auth/logout', {}).subscribe();
    const logoutReq = httpMock.expectOne('/api/auth/logout');
    expect(logoutReq.request.headers.get('X-XSRF-TOKEN')).toBe('cookie-xsrf-123');
    logoutReq.flush(null, { status: 204, statusText: 'No Content' });
  });

  it('debería usar el csrfToken en memoria como respaldo si document.cookie aún no es accesible', () => {
    http.get('/api/auth/csrf').subscribe();
    httpMock.expectOne('/api/auth/csrf').flush({
      headerName: 'X-XSRF-TOKEN',
      parameterName: '_csrf',
      token: 'memory-xsrf-fallback',
    });

    // Aseguramos uso mediante initCsrf()
    authService.initCsrf().subscribe();
    httpMock.expectOne('/api/auth/csrf').flush({
      headerName: 'X-XSRF-TOKEN',
      parameterName: '_csrf',
      token: 'memory-xsrf-fallback',
    });

    http.post('/api/documentos/1/archivar', {}).subscribe();
    const postReq = httpMock.expectOne('/api/documentos/1/archivar');
    expect(postReq.request.headers.get('X-XSRF-TOKEN')).toBe('memory-xsrf-fallback');
    postReq.flush({});
  });

  it('debería limpiar sesión y redirigir a /login cuando una petición protegida recibe 401 (sesión expirada)', async () => {
    authService.setAuthenticatedUser(MOCK_USER);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const reqPromise = firstValueFrom(http.get('/api/documentos')).catch((e) => e);
    httpMock
      .expectOne('/api/documentos')
      .flush(
        { status: 401, message: 'Sesión inválida' },
        { status: 401, statusText: 'Unauthorized' },
      );

    const err = await reqPromise;
    expect(err).toBeTruthy();
    expect(authService.isAuthenticated()).toBe(false);
    expect(notificationSpy.warning).toHaveBeenCalledWith(
      'Tu sesión ha expirado. Inicia sesión nuevamente.',
    );
    expect(navSpy).toHaveBeenCalledWith(['/login'], expect.any(Object));
  });

  it('debería manejar 403 normal y 403 cuando requiere cambio obligatorio de contraseña', async () => {
    authService.setAuthenticatedUser({ ...MOCK_USER, requiereCambioPassword: false });

    const promise1 = firstValueFrom(http.delete('/api/documentos/10')).catch((e) => e);
    httpMock
      .expectOne('/api/documentos/10')
      .flush(
        { status: 403, message: 'No tiene autorización para eliminar este documento' },
        { status: 403, statusText: 'Forbidden' },
      );
    await promise1;
    expect(notificationSpy.error).toHaveBeenCalledWith(
      'No tiene autorización para eliminar este documento',
    );

    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    authService.setAuthenticatedUser({ ...MOCK_USER, requiereCambioPassword: true });
    const promise2 = firstValueFrom(http.get('/api/documentos')).catch((e) => e);
    httpMock
      .expectOne('/api/documentos')
      .flush(
        { status: 403, message: 'Debe cambiar su contraseña inicial antes de acceder a este módulo' },
        { status: 403, statusText: 'Forbidden' },
      );
    await promise2;
    expect(notificationSpy.warning).toHaveBeenCalled();
    expect(navSpy).toHaveBeenCalledWith(['/auth/change-password']);
  });

  it('debería notificar 429 rate limiting y omitir toast en 409 de duplicado SHA-256 o cuando SKIP_ERROR_TOAST=true', async () => {
    const ratePromise = firstValueFrom(
      http.post('/api/auth/login', { username: 'a', password: 'b' }),
    ).catch((e) => e);
    httpMock
      .expectOne('/api/auth/login')
      .flush(
        { status: 429, message: 'Demasiados intentos fallidos de inicio de sesión.' },
        { status: 429, statusText: 'Too Many Requests' },
      );
    await ratePromise;
    expect(notificationSpy.warning).toHaveBeenCalledWith(
      'Demasiados intentos fallidos de inicio de sesión.',
    );

    notificationSpy.warning.mockClear();

    const dupPromise = firstValueFrom(http.post('/api/documentos', {})).catch((e) => e);
    httpMock
      .expectOne('/api/documentos')
      .flush(
        { status: 409, duplicadoDetectado: true, sha256: 'abc', cantidadCoincidencias: 1 },
        { status: 409, statusText: 'Conflict' },
      );
    await dupPromise;
    expect(notificationSpy.warning).not.toHaveBeenCalled();

    const silentPromise = firstValueFrom(
      http.get('/api/auth/csrf', { context: new HttpContext().set(SKIP_ERROR_TOAST, true) }),
    ).catch((e) => e);
    httpMock
      .expectOne('/api/auth/csrf')
      .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown Error' });
    await silentPromise;
    expect(notificationSpy.error).not.toHaveBeenCalled();
  });
});
