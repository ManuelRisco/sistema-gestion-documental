import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { ApiError, DuplicateFileWarningResponse } from '../models';
import { AuthService } from '../services/auth.service';
import { NotificationService } from '../services/notification.service';
import { SKIP_ERROR_TOAST } from './http-context.tokens';

function extractApiMessage(error: HttpErrorResponse): string | null {
  const payload = error.error as Partial<ApiError> | string | null;
  if (!payload) {
    return null;
  }
  if (typeof payload === 'object' && typeof payload.message === 'string' && payload.message.trim()) {
    return payload.message;
  }
  return null;
}

function isDuplicateFileWarning(error: HttpErrorResponse): boolean {
  const payload = error.error as Partial<DuplicateFileWarningResponse> | null;
  return Boolean(payload && typeof payload === 'object' && payload.duplicadoDetectado === true);
}

export const httpErrorInterceptor: HttpInterceptorFn = (req, next) => {
  const router = inject(Router);
  const authService = inject(AuthService);
  const notification = inject(NotificationService);

  return next(req).pipe(
    catchError((error: unknown) => {
      if (!(error instanceof HttpErrorResponse)) {
        return throwError(() => error);
      }

      const skipToast = req.context.get(SKIP_ERROR_TOAST);
      const apiMessage = extractApiMessage(error);
      const isAuthCheckOrLogin =
        req.url.endsWith('/auth/me') ||
        req.url.endsWith('/auth/login') ||
        req.url.endsWith('/auth/csrf');

      if (error.status === 0) {
        if (!skipToast) {
          notification.error(
            'No se pudo conectar con el servidor. Verifica tu conexión e intenta nuevamente.',
          );
        }
      } else if (error.status === 401) {
        if (!isAuthCheckOrLogin) {
          authService.clearClientState();
          if (!skipToast) {
            notification.warning('Tu sesión ha expirado. Inicia sesión nuevamente.');
          }
          const currentUrl = router.url;
          if (!currentUrl.startsWith('/login')) {
            void router.navigate(['/login'], {
              queryParams:
                currentUrl && currentUrl !== '/' ? { redirect: currentUrl } : undefined,
            });
          }
        }
      } else if (error.status === 403) {
        const mustChangePassword =
          authService.requiresPasswordChange() ||
          Boolean(apiMessage?.toLowerCase().includes('contraseña inicial'));

        if (mustChangePassword) {
          if (!skipToast) {
            notification.warning(
              apiMessage ?? 'Debes actualizar tu contraseña inicial antes de continuar.',
            );
          }
          if (!router.url.startsWith('/auth/change-password')) {
            void router.navigate(['/auth/change-password']);
          }
        } else if (!skipToast) {
          notification.error(
            apiMessage ?? 'No tienes autorización para realizar esta operación.',
          );
        }
      } else if (error.status === 409) {
        if (!isDuplicateFileWarning(error) && !skipToast) {
          notification.warning(
            apiMessage ?? 'Se produjo un conflicto con el estado actual del recurso.',
          );
        }
      } else if (error.status === 429) {
        if (!skipToast) {
          notification.warning(
            apiMessage ??
              'Demasiadas solicitudes o intentos fallidos. Espera unos minutos antes de reintentar.',
          );
        }
      } else if (error.status >= 500) {
        if (!skipToast) {
          notification.error(
            'Ocurrió un error interno en el servidor. Intenta nuevamente más tarde.',
          );
        }
      }

      return throwError(() => error);
    }),
  );
};
