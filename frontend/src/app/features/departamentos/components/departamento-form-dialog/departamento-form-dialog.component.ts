import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { finalize } from 'rxjs';
import { ApiError, DepartamentoRequest, DepartamentoResponse } from '../../../../core/models';
import { DepartamentoService } from '../../../../core/services/departamento.service';
import { NotificationService } from '../../../../core/services/notification.service';

export interface DepartamentoFormDialogData {
  mode: 'create' | 'edit';
  departamento?: DepartamentoResponse;
}

@Component({
  selector: 'app-departamento-form-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  templateUrl: './departamento-form-dialog.component.html',
  styleUrl: './departamento-form-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DepartamentoFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly dialogRef = inject(
    MatDialogRef<DepartamentoFormDialogComponent, DepartamentoResponse>,
  );
  protected readonly data = inject<DepartamentoFormDialogData>(MAT_DIALOG_DATA);
  private readonly departamentoService = inject(DepartamentoService);
  private readonly notification = inject(NotificationService);

  protected readonly isCreate = this.data.mode === 'create';
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly form = this.fb.nonNullable.group({
    codigo: [
      '',
      [
        Validators.required,
        Validators.minLength(2),
        Validators.maxLength(15),
        Validators.pattern(/^[A-Za-z0-9_-]+$/),
      ],
    ],
    nombre: ['', [Validators.required, Validators.maxLength(100)]],
    descripcion: ['', [Validators.maxLength(255)]],
  });

  ngOnInit(): void {
    if (!this.isCreate && this.data.departamento) {
      this.form.patchValue({
        codigo: this.data.departamento.codigo,
        nombre: this.data.departamento.nombre,
        descripcion: this.data.departamento.descripcion ?? '',
      });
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
    const payload: DepartamentoRequest = {
      codigo: raw.codigo.trim().toUpperCase(),
      nombre: raw.nombre.trim(),
      descripcion: raw.descripcion.trim() || null,
    };

    this.saving.set(true);
    this.errorMessage.set(null);

    const request$ =
      !this.isCreate && this.data.departamento
        ? this.departamentoService.actualizar(this.data.departamento.id, payload)
        : this.departamentoService.crear(payload);

    request$.pipe(finalize(() => this.saving.set(false))).subscribe({
      next: (saved) => {
        this.notification.success(
          this.isCreate ? 'Departamento registrado' : 'Departamento actualizado',
        );
        this.dialogRef.close(saved);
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
    return 'No se pudo guardar el departamento.';
  }
}
