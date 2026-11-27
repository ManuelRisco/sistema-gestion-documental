import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { finalize } from 'rxjs';
import { ApiError, CategoriaRequest, CategoriaResponse } from '../../../../core/models';
import { CategoriaService } from '../../../../core/services/categoria.service';
import { NotificationService } from '../../../../core/services/notification.service';

export interface CategoriaFormDialogData {
  mode: 'create' | 'edit';
  categoria?: CategoriaResponse;
}

@Component({
  selector: 'app-categoria-form-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
  ],
  templateUrl: './categoria-form-dialog.component.html',
  styleUrl: './categoria-form-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoriaFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly dialogRef = inject(
    MatDialogRef<CategoriaFormDialogComponent, CategoriaResponse>,
  );
  protected readonly data = inject<CategoriaFormDialogData>(MAT_DIALOG_DATA);
  private readonly categoriaService = inject(CategoriaService);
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
        Validators.maxLength(20),
        Validators.pattern(/^[A-Za-z0-9_-]+$/),
      ],
    ],
    nombre: ['', [Validators.required, Validators.maxLength(100)]],
    descripcion: ['', [Validators.maxLength(255)]],
    requiereOcrPorDefecto: [true],
  });

  ngOnInit(): void {
    if (!this.isCreate && this.data.categoria) {
      this.form.patchValue({
        codigo: this.data.categoria.codigo,
        nombre: this.data.categoria.nombre,
        descripcion: this.data.categoria.descripcion ?? '',
        requiereOcrPorDefecto: this.data.categoria.requiereOcrPorDefecto,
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
    const payload: CategoriaRequest = {
      codigo: raw.codigo.trim().toUpperCase(),
      nombre: raw.nombre.trim(),
      descripcion: raw.descripcion.trim() || null,
      requiereOcrPorDefecto: raw.requiereOcrPorDefecto,
    };

    this.saving.set(true);
    this.errorMessage.set(null);

    const request$ =
      !this.isCreate && this.data.categoria
        ? this.categoriaService.actualizar(this.data.categoria.id, payload)
        : this.categoriaService.crear(payload);

    request$.pipe(finalize(() => this.saving.set(false))).subscribe({
      next: (saved) => {
        this.notification.success(
          this.isCreate ? 'Categoría registrada' : 'Categoría actualizada',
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
    return 'No se pudo guardar la categoría.';
  }
}
