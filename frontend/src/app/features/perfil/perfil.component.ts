import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormBuilder,
  FormGroupDirective,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Router } from '@angular/router';
import { finalize, startWith } from 'rxjs';
import { ApiError, RolCodigo } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { NotificationService } from '../../core/services/notification.service';
import {
  PASSWORD_MAX_LENGTH,
  PASSWORD_MIN_LENGTH,
  evaluatePasswordPolicy,
  newPasswordDifferentValidator,
  passwordPolicyValidator,
  passwordsMatchValidator,
} from '../../core/validators/password-policy.validator';
import {
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
} from '../../shared';

const ROLE_LABELS: Record<RolCodigo, string> = {
  ADMIN_TI: 'Administrador TI',
  RESPONSABLE_AREA: 'Responsable de área',
  EMPLEADO: 'Empleado',
};

@Component({
  selector: 'app-perfil',
  standalone: true,
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressSpinnerModule,
    StatusBadgeComponent,
    LoadingStateComponent,
    EmptyStateComponent,
  ],
  templateUrl: './perfil.component.html',
  styleUrl: './perfil.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PerfilComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly authService = inject(AuthService);
  private readonly notification = inject(NotificationService);
  private readonly router = inject(Router);

  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly submitting = signal(false);
  protected readonly passwordError = signal<string | null>(null);

  protected readonly hideCurrent = signal(true);
  protected readonly hideNew = signal(true);
  protected readonly hideConfirm = signal(true);

  protected readonly user = this.authService.user;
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
    const pwd = this.newPasswordSignal() ?? '';
    const confirm = this.confirmPasswordSignal() ?? '';
    return Boolean(pwd) && pwd === confirm;
  });

  protected readonly isDifferentFromCurrent = computed(() => {
    const current = this.currentPasswordSignal() ?? '';
    const pwd = this.newPasswordSignal() ?? '';
    return Boolean(pwd) && current !== pwd;
  });

  ngOnInit(): void {
    this.cargarPerfil();
  }

  protected cargarPerfil(): void {
    this.loading.set(true);
    this.loadError.set(null);

    this.authService
      .fetchCurrentUser(true)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        error: (err: unknown) => {
          if (err instanceof HttpErrorResponse && err.status === 401) {
            this.authService.clearClientState();
            void this.router.navigate(['/login']);
            return;
          }
          this.loadError.set(
            this.resolveError(err, 'No se pudo cargar la información de tu perfil.'),
          );
        },
      });
  }

  protected onSubmit(pwdForm: FormGroupDirective): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }

    this.passwordError.set(null);
    this.submitting.set(true);

    const { passwordActual, passwordNueva } = this.form.getRawValue();
    this.authService
      .changePassword({ passwordActual, passwordNueva })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          pwdForm.resetForm({
            passwordActual: '',
            passwordNueva: '',
            confirmarPassword: '',
          });
          this.hideCurrent.set(true);
          this.hideNew.set(true);
          this.hideConfirm.set(true);
          this.notification.success('Contraseña actualizada.');
        },
        error: (err: unknown) => {
          this.passwordError.set(
            this.resolveError(err, 'No se pudo actualizar la contraseña.'),
          );
        },
      });
  }

  protected formatRoles(roles: readonly RolCodigo[]): string {
    return roles.map((r) => ROLE_LABELS[r] ?? r).join(', ');
  }

  private resolveError(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const apiMsg = (err.error as Partial<ApiError> | null)?.message;
      if (apiMsg) {
        return apiMsg;
      }
      if (err.status === 0) {
        return 'No se pudo conectar con el servidor.';
      }
    }
    return fallback;
  }
}

