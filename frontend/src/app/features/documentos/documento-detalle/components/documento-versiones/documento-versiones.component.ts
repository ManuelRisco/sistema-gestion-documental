import { DatePipe } from '@angular/common';
import { HttpErrorResponse, HttpEventType } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { Subscription } from 'rxjs';
import { environment } from '../../../../../../environments/environment';
import {
  ApiError,
  DocumentoVersionResponse,
  DuplicateFileWarningResponse,
  EstadoAntivirus,
} from '../../../../../core/models';
import { DocumentoService } from '../../../../../core/services/documento.service';
import { NotificationService } from '../../../../../core/services/notification.service';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
  EmptyStateComponent,
  FileSizePipe,
  LoadingStateComponent,
  StatusBadgeComponent,
  StatusBadgeVariant,
} from '../../../../../shared';
import { resolvePreviewKind } from '../documento-visor/documento-visor.component';

const MAX_UPLOAD_BYTES = environment.maxUploadSizeMb * 1024 * 1024;
const ALLOWED_EXTENSIONS = new Set<string>(environment.allowedExtensions);

@Component({
  selector: 'app-documento-versiones',
  standalone: true,
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatTableModule,
    FileSizePipe,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './documento-versiones.component.html',
  styleUrl: './documento-versiones.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoVersionesComponent {
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly documentoService = inject(DocumentoService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);

  private activeUploadSub: Subscription | null = null;

  readonly documentoId = input.required<number>();
  readonly versiones = input.required<DocumentoVersionResponse[]>();
  readonly canUploadNewVersion = input<boolean>(false);
  readonly loading = input<boolean>(false);

  readonly previewVersion = output<DocumentoVersionResponse>();
  readonly downloadVersion = output<DocumentoVersionResponse>();
  readonly ocrVersion = output<DocumentoVersionResponse>();
  readonly versionUploaded = output<DocumentoVersionResponse>();

  protected readonly displayedColumns = [
    'version',
    'archivo',
    'fecha',
    'usuario',
    'tamano',
    'antivirus',
    'acciones',
  ];

  protected readonly showUploadForm = signal(false);
  protected readonly selectedFile = signal<File | null>(null);
  protected readonly fileError = signal<string | null>(null);
  protected readonly uploading = signal(false);
  protected readonly uploadProgress = signal(0);
  protected readonly acceptAttribute = environment.allowedExtensions
    .map((ext) => `.${ext}`)
    .join(',');

  protected readonly form = this.fb.nonNullable.group({
    comentarioVersion: ['', [Validators.maxLength(500)]],
  });

  constructor() {
    this.destroyRef.onDestroy(() => this.activeUploadSub?.unsubscribe());
  }

  protected toggleUploadForm(): void {
    if (this.uploading()) {
      return;
    }
    this.showUploadForm.update((v) => !v);
    if (!this.showUploadForm()) {
      this.resetForm();
    }
  }

  protected onFileSelected(event: Event): void {
    const inputEl = event.target as HTMLInputElement;
    const file = inputEl.files?.[0] ?? null;
    if (file) {
      this.asignarArchivo(file);
    }
    inputEl.value = '';
  }

  protected canPreview(version: DocumentoVersionResponse): boolean {
    return resolvePreviewKind(version) !== 'unsupported';
  }

  protected antivirusVariant(estado: EstadoAntivirus): StatusBadgeVariant {
    switch (estado) {
      case 'LIMPIO':
        return 'success';
      case 'INFECTADO':
      case 'ERROR':
        return 'error';
      case 'PENDIENTE':
        return 'warning';
      default:
        return 'neutral';
    }
  }

  protected subirVersion(): void {
    if (this.uploading()) {
      return;
    }
    const file = this.selectedFile();
    if (!file) {
      this.fileError.set('Selecciona un archivo.');
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    this.enviarVersion(false);
  }

  protected cancelarSubida(): void {
    if (!this.uploading()) {
      return;
    }
    this.activeUploadSub?.unsubscribe();
    this.activeUploadSub = null;
    this.uploading.set(false);
    this.uploadProgress.set(0);
    this.notification.warning('Subida cancelada');
  }

  private asignarArchivo(file: File): void {
    const lastDot = file.name.lastIndexOf('.');
    const ext = lastDot >= 0 ? file.name.slice(lastDot + 1).toLowerCase() : '';
    if (!ext || !ALLOWED_EXTENSIONS.has(ext)) {
      this.selectedFile.set(null);
      this.fileError.set('Formato no permitido');
      this.notification.error('Formato no permitido');
      return;
    }

    if (file.size <= 0) {
      this.selectedFile.set(null);
      this.fileError.set('Archivo vacío');
      return;
    }

    if (file.size > MAX_UPLOAD_BYTES) {
      this.selectedFile.set(null);
      this.fileError.set('Archivo demasiado grande');
      this.notification.error('Archivo demasiado grande');
      return;
    }

    this.fileError.set(null);
    this.selectedFile.set(file);
  }

  private enviarVersion(confirmarDuplicado: boolean): void {
    const file = this.selectedFile();
    if (!file) {
      return;
    }

    this.activeUploadSub?.unsubscribe();
    this.uploading.set(true);
    this.uploadProgress.set(0);

    const comentarioVersion = this.form.controls.comentarioVersion.value.trim() || undefined;

    this.activeUploadSub = this.documentoService
      .subirNuevaVersion(this.documentoId(), file, {
        confirmarDuplicado,
        comentarioVersion,
      })
      .subscribe({
        next: (event) => {
          if (event.type === HttpEventType.UploadProgress) {
            const total = event.total ?? file.size;
            const percent = total > 0 ? Math.min(100, Math.round((100 * event.loaded) / total)) : 0;
            this.uploadProgress.set(percent);
          } else if (event.type === HttpEventType.Response && event.body) {
            this.uploading.set(false);
            this.uploadProgress.set(100);
            this.notification.success('Versión registrada');
            this.resetForm();
            this.showUploadForm.set(false);
            this.versionUploaded.emit(event.body);
          }
        },
        error: (error: unknown) => {
          this.uploading.set(false);
          this.uploadProgress.set(0);
          this.handleError(error);
        },
      });
  }

  private handleError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 409) {
        const warning = error.error as Partial<DuplicateFileWarningResponse> | null;
        if (warning?.duplicadoDetectado) {
          this.notification.warning('Documento duplicado');
          const visibles = warning.documentosCoincidentesVisibles ?? [];
          const dialogData: ConfirmDialogData = {
            title: 'Este archivo ya existe.',
            message: '¿Continuar con el registro de la nueva versión?',
            details: visibles.length > 0 ? visibles : undefined,
            confirmText: 'Continuar',
            cancelText: 'Cancelar',
            tone: 'warning',
            icon: 'content_copy',
          };

          this.dialog
            .open(ConfirmDialogComponent, { data: dialogData, width: '440px' })
            .afterClosed()
            .subscribe((confirmed) => {
              if (confirmed) {
                this.enviarVersion(true);
              }
            });
          return;
        }
      }

      if (error.status === 413) {
        this.fileError.set('Archivo demasiado grande');
        this.notification.error('Archivo demasiado grande');
        return;
      }

      const apiErr = error.error as Partial<ApiError> | null;
      const msg = apiErr?.message?.trim() || 'Error al registrar';
      this.fileError.set(msg);
      this.notification.error(msg);
      return;
    }

    this.fileError.set('Error al registrar');
    this.notification.error('Error al registrar');
  }

  private resetForm(): void {
    this.selectedFile.set(null);
    this.fileError.set(null);
    this.uploadProgress.set(0);
    this.form.reset({ comentarioVersion: '' });
  }
}
