import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Router } from '@angular/router';
import { finalize, startWith } from 'rxjs';
import { AuthService } from '../../../core/services/auth.service';
import { NotificationService } from '../../../core/services/notification.service';
import {
  PASSWORD_MAX_LENGTH,
  PASSWORD_MIN_LENGTH,
  evaluatePasswordPolicy,
  newPasswordDifferentValidator,
  passwordPolicyValidator,
  passwordsMatchValidator,
} from '../../../core/validators/password-policy.validator';

@Component({
  selector: 'app-force-change-password',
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
  templateUrl: './force-change-password.component.html',
  styleUrl: './force-change-password.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ForceChangePasswordComponent {
  private readonly fb = inject(FormBuilder);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly notification = inject(NotificationService);

  protected readonly hideCurrent = signal(true);
  protected readonly hideNew = signal(true);
  protected readonly hideConfirm = signal(true);
  protected readonly submitting = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly currentUser = this.authService.user;
  protected readonly fullName = this.authService.fullName;

  protected readonly form = this.fb.nonNullable.group(
    {
      passwordActual: ['', [Validators.required]],
      passwordNueva: [
        '',
        [
          Validators.required,
          Validators.minLength(PASSWORD_MIN_LENGTH),
          Validators.maxLength(PASSWORD_MAX_LENGTH),
          passwordPolicyValidator,
        ],
      ],
      confirmarPassword: ['', [Validators.required]],
    },
    {
      validators: [passwordsMatchValidator, newPasswordDifferentValidator],
    },
  );

  private readonly newPasswordSignal = toSignal(
    this.form.controls.passwordNueva.valueChanges.pipe(startWith('')),
    { initialValue: '' },
  );

  private readonly confirmPasswordSignal = toSignal(
    this.form.controls.confirmarPassword.valueChanges.pipe(startWith('')),
    { initialValue: '' },
  );

  private readonly currentPasswordSignal = toSignal(
    this.form.controls.passwordActual.valueChanges.pipe(startWith('')),
    { initialValue: '' },
  );

  protected readonly policyChecks = computed(() =>
    evaluatePasswordPolicy(this.newPasswordSignal()),
  );

  protected readonly passwordsMatch = computed(() => {
    const pwd = this.newPasswordSignal();
    const confirm = this.confirmPasswordSignal();
    return Boolean(pwd) && pwd === confirm;
  });

  protected readonly isDifferentFromCurrent = computed(() => {
    const current = this.currentPasswordSignal();
    const pwd = this.newPasswordSignal();
    return Boolean(pwd) && current !== pwd;
  });

  protected onSubmit(): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }

    this.errorMessage.set(null);
    this.submitting.set(true);

    const { passwordActual, passwordNueva } = this.form.getRawValue();
    this.authService
      .changePassword({ passwordActual, passwordNueva })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.notification.success(
            'Contraseña actualizada correctamente. Ya puedes operar en el sistema.',
          );
          void this.router.navigate(['/dashboard']);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveErrorMessage(error));
        },
      });
  }

  protected onLogout(): void {
    this.authService.logout().subscribe();
  }

  private resolveErrorMessage(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      const apiMsg = (error.error as { message?: string } | null)?.message;
      if (apiMsg) {
        return apiMsg;
      }
      if (error.status === 0) {
        return 'No se pudo conectar con el servidor. Verifica tu conexión.';
      }
    }
    return 'No se pudo actualizar la contraseña. Verifica los datos ingresados.';
  }
}
