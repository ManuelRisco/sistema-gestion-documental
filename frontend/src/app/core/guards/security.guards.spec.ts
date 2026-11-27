import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  GuardResult,
  MaybeAsync,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { firstValueFrom, isObservable } from 'rxjs';
import { vi } from 'vitest';
import { AuthUserResponse } from '../models';
import { AuthService } from '../services/auth.service';
import { NotificationService } from '../services/notification.service';
import { authGuard } from './auth.guard';
import { guestGuard } from './guest.guard';
import {
  passwordChangeGuard,
  pendingPasswordChangeOnlyGuard,
} from './password-change.guard';
import { roleGuard, uploadPermissionGuard } from './role.guard';

const BASE_USER: AuthUserResponse = {
  id: 3,
  username: 'emp.ventas',
  email: 'ventas@tecnofilm.com.pe',
  nombres: 'Empleado',
  apellidos: 'Ventas',
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

async function resolveGuardResult(result: MaybeAsync<GuardResult>): Promise<GuardResult> {
  if (isObservable(result)) {
    return firstValueFrom(result);
  }
  return result;
}

describe('Guards de seguridad', () => {
  let authService: AuthService;
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: NotificationService,
          useValue: {
            success: vi.fn(),
            warning: vi.fn(),
            error: vi.fn(),
            info: vi.fn(),
          },
        },
      ],
    });
    authService = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('authGuard debe esperar inicialización tras recarga y permitir acceso sin pasar por login si /me autentica', async () => {
    const resultPromise = TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        authGuard({} as ActivatedRouteSnapshot, { url: '/documentos' } as RouterStateSnapshot),
      ),
    );

    httpMock.expectOne('/api/auth/csrf').flush({ headerName: 'X-XSRF-TOKEN', parameterName: '_csrf', token: 't' });
    httpMock.expectOne('/api/auth/me').flush(BASE_USER);

    const res = await resultPromise;
    expect(res).toBe(true);
  });

  it('authGuard debe redirigir a /login con redirect cuando el usuario no está autenticado', async () => {
    authService.setAuthenticatedUser(null);

    const res = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        authGuard({} as ActivatedRouteSnapshot, { url: '/documentos' } as RouterStateSnapshot),
      ),
    );

    expect(res instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(res as UrlTree)).toBe('/login?redirect=%2Fdocumentos');
  });

  it('guestGuard debe redirigir a /dashboard si ya está autenticado y a /auth/change-password si debe cambiar clave', async () => {
    authService.setAuthenticatedUser(BASE_USER);
    const toDash = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guestGuard({} as ActivatedRouteSnapshot, { url: '/login' } as RouterStateSnapshot),
      ),
    );
    expect(router.serializeUrl(toDash as UrlTree)).toBe('/dashboard');

    authService.setAuthenticatedUser({ ...BASE_USER, requiereCambioPassword: true });
    const toChange = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        guestGuard({} as ActivatedRouteSnapshot, { url: '/login' } as RouterStateSnapshot),
      ),
    );
    expect(router.serializeUrl(toChange as UrlTree)).toBe('/auth/change-password');
  });

  it('passwordChangeGuard debe bloquear acceso al resto de módulos cuando requiereCambioPassword = true', async () => {
    authService.setAuthenticatedUser({ ...BASE_USER, requiereCambioPassword: true });

    const res = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        passwordChangeGuard(
          {} as ActivatedRouteSnapshot,
          { url: '/dashboard' } as RouterStateSnapshot,
        ),
      ),
    );
    expect(router.serializeUrl(res as UrlTree)).toBe('/auth/change-password');

    const allowChangePage = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        pendingPasswordChangeOnlyGuard(
          {} as ActivatedRouteSnapshot,
          { url: '/auth/change-password' } as RouterStateSnapshot,
        ),
      ),
    );
    expect(allowChangePage).toBe(true);
  });

  it('roleGuard y uploadPermissionGuard deben restringir módulos según rol y permiso de carga', async () => {
    authService.setAuthenticatedUser(BASE_USER);

    const adminOnlyGuard = roleGuard(['ADMIN_TI']);
    const deniedAdmin = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        adminOnlyGuard(
          {} as ActivatedRouteSnapshot,
          { url: '/usuarios' } as RouterStateSnapshot,
        ),
      ),
    );
    expect(router.serializeUrl(deniedAdmin as UrlTree)).toBe('/dashboard');

    const deniedUpload = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        uploadPermissionGuard(
          {} as ActivatedRouteSnapshot,
          { url: '/documentos/nuevo' } as RouterStateSnapshot,
        ),
      ),
    );
    expect(router.serializeUrl(deniedUpload as UrlTree)).toBe('/documentos');

    authService.setAuthenticatedUser({ ...BASE_USER, roles: ['ADMIN_TI'] });
    const allowedAdmin = await TestBed.runInInjectionContext(() =>
      resolveGuardResult(
        adminOnlyGuard(
          {} as ActivatedRouteSnapshot,
          { url: '/usuarios' } as RouterStateSnapshot,
        ),
      ),
    );
    expect(allowedAdmin).toBe(true);
  });
});
