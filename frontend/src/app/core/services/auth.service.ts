import { HttpClient, HttpContext, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import {
  Observable,
  catchError,
  finalize,
  map,
  of,
  shareReplay,
  switchMap,
  tap,
  throwError,
} from 'rxjs';
import { environment } from '../../../environments/environment';
import { SKIP_ERROR_TOAST } from '../interceptors/http-context.tokens';
import {
  AuthUserResponse,
  CambiarPasswordRequest,
  CsrfTokenResponse,
  LoginRequest,
  RolCodigo,
} from '../models';

export type AuthSessionStatus =
  | 'pending'
  | 'authenticated'
  | 'unauthenticated'
  | 'connection_error';

export interface UserDepartmentSummary {
  id: number;
  codigo: string;
  nombre: string;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly authApiUrl = `${environment.apiBaseUrl}/auth`;

  private readonly _user = signal<AuthUserResponse | null>(null);
  private readonly _csrfToken = signal<string | null>(null);
  private readonly _initialized = signal<boolean>(false);
  private readonly _initializing = signal<boolean>(false);
  private readonly _sessionStatus = signal<AuthSessionStatus>('pending');
  private readonly _connectionError = signal<string | null>(null);

  private inFlightInit$: Observable<AuthUserResponse | null> | null = null;

  readonly user = this._user.asReadonly();
  readonly csrfToken = this._csrfToken.asReadonly();
  readonly initialized = this._initialized.asReadonly();
  readonly initializing = this._initializing.asReadonly();
  readonly sessionStatus = this._sessionStatus.asReadonly();
  readonly connectionError = this._connectionError.asReadonly();

  readonly isAuthenticated = computed(() => this._user() !== null);
  readonly roles = computed<readonly RolCodigo[]>(() => this._user()?.roles ?? []);
  readonly department = computed<UserDepartmentSummary | null>(() => {
    const current = this._user();
    if (!current) {
      return null;
    }
    return {
      id: current.departamentoId,
      codigo: current.departamentoCodigo,
      nombre: current.departamentoNombre,
    };
  });
  readonly requiresPasswordChange = computed(
    () => this._user()?.requiereCambioPassword === true,
  );
  readonly canUploadDocuments = computed(() => {
    const current = this._user();
    if (!current) {
      return false;
    }
    if (
      current.roles.includes('ADMIN_TI') ||
      current.roles.includes('RESPONSABLE_AREA')
    ) {
      return true;
    }
    return current.puedeSubirDocumentos === true;
  });
  readonly fullName = computed(() => {
    const current = this._user();
    if (!current) {
      return '';
    }
    return `${current.nombres} ${current.apellidos}`.trim() || current.username;
  });

  initCsrf(silent = false): Observable<CsrfTokenResponse> {
    const context = silent
      ? new HttpContext().set(SKIP_ERROR_TOAST, true)
      : undefined;

    return this.http
      .get<CsrfTokenResponse>(`${this.authApiUrl}/csrf`, { context })
      .pipe(
        tap((response) => {
          this._csrfToken.set(response.token);
        }),
      );
  }

  fetchCurrentUser(silent = false): Observable<AuthUserResponse> {
    const context = silent
      ? new HttpContext().set(SKIP_ERROR_TOAST, true)
      : undefined;

    return this.http
      .get<AuthUserResponse>(`${this.authApiUrl}/me`, { context })
      .pipe(
        tap((user) => {
          this.setAuthenticatedUser(user);
        }),
      );
  }

  /**
   * Inicializa CSRF y recupera una sesión HTTP existente al arranque de Angular.
   * Distingue explícitamente entre sesión anónima (401) y error de red/servidor (0 / >=500).
   */
  initializeSession(): Observable<AuthUserResponse | null> {
    if (this.inFlightInit$) {
      return this.inFlightInit$;
    }

    this._initializing.set(true);
    this._connectionError.set(null);

    const request$ = this.initCsrf(true).pipe(
      switchMap(() => this.fetchCurrentUser(true)),
      catchError((error: unknown) => {
        if (error instanceof HttpErrorResponse && error.status === 401) {
          this.clearClientState();
          return of(null);
        }

        const isConnectivityOrServerError =
          error instanceof HttpErrorResponse &&
          (error.status === 0 || error.status >= 500);

        if (isConnectivityOrServerError) {
          this._user.set(null);
          this._sessionStatus.set('connection_error');
          this._connectionError.set(
            'No se pudo establecer conexión con el servidor. Verifica tu red o que el servicio esté disponible.',
          );
          return of(null);
        }

        this.clearClientState();
        return of(null);
      }),
      finalize(() => {
        this._initialized.set(true);
        this._initializing.set(false);
        this.inFlightInit$ = null;
      }),
      shareReplay(1),
    );

    this.inFlightInit$ = request$;
    return request$;
  }

  ensureInitialized(): Observable<void> {
    if (this._initialized()) {
      return of(void 0);
    }
    return this.initializeSession().pipe(map(() => void 0));
  }

  login(payload: LoginRequest): Observable<AuthUserResponse> {
    return this.initCsrf(false).pipe(
      switchMap(() =>
        this.http.post<AuthUserResponse>(`${this.authApiUrl}/login`, payload),
      ),
      tap((user) => {
        this.setAuthenticatedUser(user);
      }),
    );
  }

  changePassword(payload: CambiarPasswordRequest): Observable<AuthUserResponse> {
    return this.http
      .post<void>(`${this.authApiUrl}/change-password`, payload)
      .pipe(switchMap(() => this.fetchCurrentUser(false)));
  }

  logout(redirectToLogin = true): Observable<void> {
    return this.http.post<void>(`${this.authApiUrl}/logout`, {}).pipe(
      catchError((error: unknown) => {
        if (error instanceof HttpErrorResponse && error.status === 401) {
          return of(void 0);
        }
        return throwError(() => error);
      }),
      finalize(() => {
        this.clearClientState();
        this._csrfToken.set(null);
        this.initCsrf(true)
          .pipe(catchError(() => of(null)))
          .subscribe();
        if (redirectToLogin) {
          void this.router.navigate(['/login']);
        }
      }),
    );
  }

  setAuthenticatedUser(user: AuthUserResponse | null): void {
    this._user.set(user);
    this._connectionError.set(null);
    this._sessionStatus.set(user ? 'authenticated' : 'unauthenticated');
    this._initialized.set(true);
  }

  clearClientState(): void {
    this._user.set(null);
    this._connectionError.set(null);
    this._sessionStatus.set('unauthenticated');
  }

  hasAnyRole(allowedRoles: readonly RolCodigo[]): boolean {
    if (allowedRoles.length === 0) {
      return true;
    }
    const current = this._user();
    if (!current) {
      return false;
    }
    return allowedRoles.some((role) => current.roles.includes(role));
  }
}
