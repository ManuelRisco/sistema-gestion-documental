import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../services/auth.service';

export const passwordChangeGuard: CanActivateFn = (_route, state) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  return authService.ensureInitialized().pipe(
    map(() => {
      if (
        authService.isAuthenticated() &&
        authService.requiresPasswordChange() &&
        !state.url.startsWith('/auth/change-password')
      ) {
        return router.createUrlTree(['/auth/change-password']);
      }
      return true;
    }),
  );
};

export const pendingPasswordChangeOnlyGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  return authService.ensureInitialized().pipe(
    map(() => {
      if (!authService.isAuthenticated()) {
        return router.createUrlTree(['/login']);
      }
      if (!authService.requiresPasswordChange()) {
        return router.createUrlTree(['/dashboard']);
      }
      return true;
    }),
  );
};
