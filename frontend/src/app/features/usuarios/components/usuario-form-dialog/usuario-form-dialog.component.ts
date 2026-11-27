import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { finalize } from 'rxjs';
import {
  ApiError,
  DepartamentoResponse,
  RolCodigo,
  UsuarioCreateRequest,
  UsuarioResponse,
  UsuarioUpdateRequest,
} from '../../../../core/models';
import { NotificationService } from '../../../../core/services/notification.service';
import { UsuarioService } from '../../../../core/services/usuario.service';
import { passwordPolicyValidator } from '../../../../core/validators/password-policy.validator';

export interface UsuarioFormDialogData {
  mode: 'create' | 'edit';
  usuario?: UsuarioResponse;
  departamentos: DepartamentoResponse[];
  isSelf: boolean;
}

export const ROL_OPTIONS: ReadonlyArray<{ value: RolCodigo; label: string }> = [
  { value: 'ADMIN_TI', label: 'Administrador TI' },
  { value: 'RESPONSABLE_AREA', label: 'Responsable de área' },
  { value: 'EMPLEADO', label: 'Empleado' },
];

@Component({
  selector: 'app-usuario-form-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
  ],
  templateUrl: './usuario-form-dialog.component.html',
  styleUrl: './usuario-form-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsuarioFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly dialogRef = inject(MatDialogRef<UsuarioFormDialogComponent, UsuarioResponse>);
  protected readonly data = inject<UsuarioFormDialogData>(MAT_DIALOG_DATA);
  private readonly usuarioService = inject(UsuarioService);
  private readonly notification = inject(NotificationService);

  protected readonly roleOptions = ROL_OPTIONS;
  protected readonly saving = signal(false);
  protected readonly hidePassword = signal(true);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly isCreate = this.data.mode === 'create';

  protected readonly departamentosDisponibles = computed(() => {
    const actives = this.data.departamentos.filter((d) => d.activo);
    const currentId = this.data.usuario?.departamentoId;
    if (!currentId || actives.some((d) => d.id === currentId)) {
      return actives;
    }
    const existing = this.data.departamentos.find((d) => d.id === currentId);
    return existing ? [existing, ...actives] : actives;
  });

  protected readonly form = this.fb.nonNullable.group({
    nombres: ['', [Validators.required, Validators.maxLength(100)]],
    apellidos: ['', [Validators.required, Validators.maxLength(100)]],
    username: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(60), Validators.pattern(/^[a-zA-Z0-9._-]+$/)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(120)]],
    password: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(72), passwordPolicyValidator]],
    departamentoId: [null as number | null, [Validators.required]],
    roles: [[] as RolCodigo[], [Validators.required]],
    puedeSubirDocumentos: [true],
  });

  ngOnInit(): void {
    if (!this.isCreate && this.data.usuario) {
      const user = this.data.usuario;
      this.form.controls.username.clearValidators();
      this.form.controls.username.disable({ emitEvent: false });
      this.form.controls.password.clearValidators();
      this.form.controls.password.disable({ emitEvent: false });

      this.form.patchValue({
        nombres: user.nombres,
        apellidos: user.apellidos,
        username: user.username,
        email: user.email,
        departamentoId: user.departamentoId,
        roles: [...user.roles],
        puedeSubirDocumentos: user.puedeSubirDocumentos,
      });

      if (this.data.isSelf) {
        this.form.controls.roles.disable({ emitEvent: false });
      }
    }
  }

  protected cancelar(): void {
    this.dialogRef.close();
  }

  protected guardar(): void {
    if (this.saving()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const raw = this.form.getRawValue();
    this.saving.set(true);
    this.errorMessage.set(null);

    if (this.isCreate) {
      const payload: UsuarioCreateRequest = {
        username: raw.username.trim().toLowerCase(),
        email: raw.email.trim().toLowerCase(),
        password: raw.password,
        nombres: raw.nombres.trim(),
        apellidos: raw.apellidos.trim(),
        departamentoId: raw.departamentoId!,
        roles: raw.roles,
        puedeSubirDocumentos: raw.puedeSubirDocumentos,
      };

      this.usuarioService
        .crear(payload)
        .pipe(finalize(() => this.saving.set(false)))
        .subscribe({
          next: (created) => {
            this.notification.success('Usuario registrado');
            this.dialogRef.close(created);
          },
          error: (error: unknown) => {
            this.errorMessage.set(this.resolveError(error));
          },
        });
      return;
    }

    const targetId = this.data.usuario?.id;
    if (!targetId) {
      this.saving.set(false);
      return;
    }

    const updatePayload: UsuarioUpdateRequest = {
      email: raw.email.trim().toLowerCase(),
      nombres: raw.nombres.trim(),
      apellidos: raw.apellidos.trim(),
      departamentoId: raw.departamentoId!,
      roles: raw.roles,
      puedeSubirDocumentos: raw.puedeSubirDocumentos,
    };

    this.usuarioService
      .actualizar(targetId, updatePayload)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (updated) => {
          this.notification.success('Usuario actualizado');
          this.dialogRef.close(updated);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveError(error));
        },
      });
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message?.trim()) {
        return apiErr.message.trim();
      }
    }
    return 'No se pudo guardar el usuario.';
  }
}
