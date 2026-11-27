import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { RolCodigo } from '../models';
import { AuthService } from '../services/auth.service';
import { NotificationService } from '../services/notification.service';

export const roleGuard = (allowedRoles: readonly RolCodigo[]): CanActivateFn => {
  return (_route, state) => {
    const authService = inject(AuthService);
    const router = inject(Router);
    const notification = inject(NotificationService);

    return authService.ensureInitialized().pipe(
      map(() => {
        if (!authService.isAuthenticated()) {
          return router.createUrlTree(['/login'], {
            queryParams:
              state.url && state.url !== '/' ? { redirect: state.url } : undefined,
          });
        }
        if (authService.requiresPasswordChange()) {
          return router.createUrlTree(['/auth/change-password']);
        }
        if (authService.hasAnyRole(allowedRoles)) {
          return true;
        }
        notification.warning('No tienes permisos suficientes para acceder a este módulo.');
        return router.createUrlTree(['/dashboard']);
      }),
    );
  };
};

export const uploadPermissionGuard: CanActivateFn = (_route, state) => {
  const authService = inject(AuthService);
  const router = inject(Router);
  const notification = inject(NotificationService);

  return authService.ensureInitialized().pipe(
    map(() => {
      if (!authService.isAuthenticated()) {
        return router.createUrlTree(['/login'], {
          queryParams:
            state.url && state.url !== '/' ? { redirect: state.url } : undefined,
        });
      }
      if (authService.requiresPasswordChange()) {
        return router.createUrlTree(['/auth/change-password']);
      }
      if (authService.canUploadDocuments()) {
        return true;
      }
      notification.warning(
        'Tu usuario no cuenta con permiso habilitado para registrar documentos.',
      );
      return router.createUrlTree(['/documentos']);
    }),
  );
};
