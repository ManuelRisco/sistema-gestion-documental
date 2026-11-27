import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../services/auth.service';

export const guestGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  return authService.ensureInitialized().pipe(
    map(() => {
      if (!authService.isAuthenticated()) {
        return true;
      }
      if (authService.requiresPasswordChange()) {
        return router.createUrlTree(['/auth/change-password']);
      }
      return router.createUrlTree(['/dashboard']);
    }),
  );
};
