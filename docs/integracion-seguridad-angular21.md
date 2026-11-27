# Integración de Seguridad: Backend Spring Boot 4.2 ↔ Frontend Angular 21

Este documento define los contratos y mecanismos de integración que utilizará el módulo `core/` de Angular 21 (a implementar completamente en la Etapa 7) para autenticarse mediante sesiones `HttpOnly` y protección CSRF contra el backend (`http://localhost:8080`).

## 1. Principios de seguridad en el cliente

- **Sin almacenamiento en `localStorage` ni `sessionStorage`:** nunca se guardan contraseñas, tokens de sesión ni credenciales en el navegador.
- **Cookie `JSESSIONID` (`HttpOnly`):** administrada automáticamente por el navegador mediante `withCredentials: true`.
- **Protección CSRF entre puertos (`localhost:4200` ↔ `localhost:8080`):**
  1. Antes de iniciar sesión, Angular invoca `GET /api/auth/csrf` con `withCredentials: true`.
  2. El backend responde con la cookie `XSRF-TOKEN` (`HttpOnly=false`, `SameSite=Lax`) y además entrega `{ headerName, parameterName, token }` en el cuerpo JSON.
  3. El interceptor CSRF personalizado lee la cookie `XSRF-TOKEN` (o el token cacheado en memoria tras `/api/auth/csrf`) y lo envía en el encabezado `X-XSRF-TOKEN` en toda petición mutante (`POST`, `PUT`, `PATCH`, `DELETE`) dirigida al backend.

---

## 2. Modelos TypeScript (`src/app/core/models/auth.model.ts`)

```typescript
export type RolNombre = 'ADMIN_TI' | 'RESPONSABLE_AREA' | 'EMPLEADO';

export interface LoginRequest {
  username: string;
  password: string;
}

export interface CambiarPasswordRequest {
  passwordActual: string;
  passwordNueva: string;
}

export interface CsrfTokenResponse {
  headerName: string;
  parameterName: string;
  token: string;
}

export interface AuthUserResponse {
  id: number;
  username: string;
  email: string;
  nombres: string;
  apellidos: string;
  departamentoId: number;
  departamentoCodigo: string;
  departamentoNombre: string;
  roles: RolNombre[];
  puedeSubirDocumentos: boolean;
  requiereCambioPassword: boolean;
  ultimoAcceso: string | null;
}

export interface ApiError {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors: Record<string, string> | null;
}
```

---

## 3. `AuthService` con Signals (`src/app/core/services/auth.service.ts`)

```typescript
import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable, catchError, finalize, of, switchMap, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AuthUserResponse,
  CambiarPasswordRequest,
  CsrfTokenResponse,
  LoginRequest,
  RolNombre,
} from '../models/auth.model';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly apiUrl = `${environment.apiUrl}/auth`;

  private readonly _user = signal<AuthUserResponse | null>(null);
  private readonly _csrfToken = signal<string | null>(null);
  private readonly _initialized = signal<boolean>(false);

  readonly user = this._user.asReadonly();
  readonly csrfToken = this._csrfToken.asReadonly();
  readonly initialized = this._initialized.asReadonly();
  readonly isAuthenticated = computed(() => this._user() !== null);
  readonly requiresPasswordChange = computed(() => this._user()?.requiereCambioPassword === true);

  initCsrf(): Observable<CsrfTokenResponse> {
    return this.http.get<CsrfTokenResponse>(`${this.apiUrl}/csrf`).pipe(
      tap((res) => this._csrfToken.set(res.token))
    );
  }

  loadSession(): Observable<AuthUserResponse | null> {
    return this.initCsrf().pipe(
      switchMap(() => this.http.get<AuthUserResponse>(`${this.apiUrl}/me`)),
      tap((user) => this._user.set(user)),
      catchError(() => {
        this._user.set(null);
        return of(null);
      }),
      finalize(() => this._initialized.set(true))
    );
  }

  login(payload: LoginRequest): Observable<AuthUserResponse> {
    return this.initCsrf().pipe(
      switchMap(() => this.http.post<AuthUserResponse>(`${this.apiUrl}/login`, payload)),
      tap((user) => this._user.set(user))
    );
  }

  changePassword(payload: CambiarPasswordRequest): Observable<void> {
    return this.http.post<void>(`${this.apiUrl}/change-password`, payload).pipe(
      switchMap(() => this.http.get<AuthUserResponse>(`${this.apiUrl}/me`)),
      tap((user) => this._user.set(user)),
      switchMap(() => of(void 0))
    );
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${this.apiUrl}/logout`, {}).pipe(
      finalize(() => {
        this._user.set(null);
        void this.router.navigate(['/login']);
      })
    );
  }

  clearClientState(): void {
    this._user.set(null);
  }

  hasAnyRole(allowedRoles: RolNombre[]): boolean {
    const current = this._user();
    if (!current) return false;
    return allowedRoles.some((rol) => current.roles.includes(rol));
  }
}
```

---

## 4. Interceptores HTTP (`src/app/core/interceptors/`)

### `credentials.interceptor.ts`
```typescript
import { HttpInterceptorFn } from '@angular/common/http';
import { environment } from '../../../environments/environment';

export const credentialsInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.url.startsWith(environment.apiUrl)) {
    return next(req.clone({ withCredentials: true }));
  }
  return next(req);
};
```

### `csrf.interceptor.ts`
```typescript
import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { environment } from '../../../environments/environment';
import { AuthService } from '../services/auth.service';

const MUTATING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

function readCookie(name: string): string | null {
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const match = document.cookie.match(new RegExp(`(?:^|; )${escaped}=([^;]*)`));
  return match ? decodeURIComponent(match[1]) : null;
}

export const csrfInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(environment.apiUrl) || !MUTATING_METHODS.has(req.method.toUpperCase())) {
    return next(req);
  }

  const authService = inject(AuthService);
  const token = readCookie('XSRF-TOKEN') ?? authService.csrfToken();

  if (token && !req.headers.has('X-XSRF-TOKEN')) {
    return next(
      req.clone({
        setHeaders: { 'X-XSRF-TOKEN': token },
      })
    );
  }
  return next(req);
};
```

### `http-error.interceptor.ts`
```typescript
import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';

export const httpErrorInterceptor: HttpInterceptorFn = (req, next) => {
  const router = inject(Router);
  const authService = inject(AuthService);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status === 401 && !req.url.endsWith('/auth/login') && !req.url.endsWith('/auth/me')) {
        authService.clearClientState();
        void router.navigate(['/login']);
      } else if (error.status === 403 && authService.requiresPasswordChange()) {
        void router.navigate(['/perfil/cambiar-password']);
      }
      return throwError(() => error);
    })
  );
};
```

---

## 5. Guards de Rutas (`src/app/core/guards/`)

### `auth.guard.ts`
```typescript
import { CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { AuthService } from '../services/auth.service';

export const authGuard: CanActivateFn = (_route, state) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (!authService.isAuthenticated()) {
    return router.createUrlTree(['/login'], { queryParams: { redirect: state.url } });
  }
  if (authService.requiresPasswordChange() && state.url !== '/perfil/cambiar-password') {
    return router.createUrlTree(['/perfil/cambiar-password']);
  }
  return true;
};
```

### `role.guard.ts`
```typescript
import { CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { AuthService } from '../services/auth.service';
import { RolNombre } from '../models/auth.model';

export const roleGuard = (allowedRoles: RolNombre[]): CanActivateFn => {
  return () => {
    const authService = inject(AuthService);
    const router = inject(Router);
    if (!authService.isAuthenticated()) {
      return router.createUrlTree(['/login']);
    }
    return authService.hasAnyRole(allowedRoles)
      ? true
      : router.createUrlTree(['/dashboard']);
  };
};
```
