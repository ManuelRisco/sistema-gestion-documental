import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginComponent {
  private readonly fb = inject(FormBuilder);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly companyName = environment.companyName;
  protected readonly appName = environment.appName;
  protected readonly hidePassword = signal(true);
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly connectionError = this.authService.connectionError;
  protected readonly retryingConnection = this.authService.initializing;

  protected readonly form = this.fb.nonNullable.group({
    username: ['', [Validators.required, Validators.maxLength(60)]],
    password: ['', [Validators.required, Validators.maxLength(72)]],
  });

  protected togglePasswordVisibility(): void {
    this.hidePassword.update((hidden) => !hidden);
  }

  protected retryConnection(): void {
    this.authService.initializeSession().subscribe((user) => {
      if (user) {
        this.navigateAfterAuth(user.requiereCambioPassword);
      }
    });
  }

  protected onSubmit(): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }

    this.errorMessage.set(null);
    this.submitting.set(true);

    const { username, password } = this.form.getRawValue();
    this.authService
      .login({ username: username.trim(), password })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (user) => {
          this.navigateAfterAuth(user.requiereCambioPassword);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveLoginError(error));
        },
      });
  }

  private navigateAfterAuth(requiresPasswordChange: boolean): void {
    if (requiresPasswordChange) {
      void this.router.navigate(['/auth/change-password']);
      return;
    }

    const redirectUrl = this.sanitizeRedirectUrl(
      this.route.snapshot.queryParamMap.get('redirect'),
    );
    void this.router.navigateByUrl(redirectUrl ?? '/dashboard');
  }

  private sanitizeRedirectUrl(rawUrl: string | null): string | null {
    if (!rawUrl || !rawUrl.startsWith('/') || rawUrl.startsWith('//')) {
      return null;
    }
    if (rawUrl.startsWith('/login') || rawUrl.startsWith('/auth/change-password')) {
      return null;
    }
    return rawUrl;
  }

  private resolveLoginError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 401) {
        return 'Credenciales inválidas o cuenta no disponible.';
      }
      if (error.status === 429) {
        const backendMessage = (error.error as { message?: string } | null)?.message;
        return (
          backendMessage ||
          'Demasiados intentos fallidos de inicio de sesión. Intenta nuevamente más tarde.'
        );
      }
      if (error.status === 0) {
        return 'No se pudo conectar con el servidor. Verifica tu conexión.';
      }
    }
    return 'No fue posible iniciar sesión en este momento. Intenta nuevamente.';
  }
}
