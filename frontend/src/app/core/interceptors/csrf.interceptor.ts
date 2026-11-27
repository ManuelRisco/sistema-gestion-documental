import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { environment } from '../../../environments/environment';
import { AuthService } from '../services/auth.service';

const MUTATING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);
const CSRF_COOKIE_NAME = 'XSRF-TOKEN';
const CSRF_HEADER_NAME = 'X-XSRF-TOKEN';

function readCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) {
    return null;
  }
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const match = document.cookie.match(new RegExp(`(?:^|; )${escaped}=([^;]*)`));
  return match ? decodeURIComponent(match[1]) : null;
}

export const csrfInterceptor: HttpInterceptorFn = (req, next) => {
  if (
    !req.url.startsWith(environment.apiBaseUrl) ||
    !MUTATING_METHODS.has(req.method.toUpperCase())
  ) {
    return next(req);
  }

  const authService = inject(AuthService);
  const token = readCookie(CSRF_COOKIE_NAME) ?? authService.csrfToken();

  if (token && !req.headers.has(CSRF_HEADER_NAME)) {
    return next(
      req.clone({
        setHeaders: {
          [CSRF_HEADER_NAME]: token,
        },
      }),
    );
  }

  return next(req);
};
