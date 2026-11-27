import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { Subscription, finalize, timer } from 'rxjs';
import {
  ApiError,
  DocumentoVersionResponse,
  EstadoOcr,
  MetodoExtraccionOcr,
  OcrResultadoResponse,
} from '../../../../../core/models';
import { NotificationService } from '../../../../../core/services/notification.service';
import { OcrService } from '../../../../../core/services/ocr.service';
import {
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
  StatusBadgeVariant,
} from '../../../../../shared';

const POLL_INTERVAL_MS = 3000;
const MAX_POLL_ATTEMPTS = 20;

function nonBlankValidator(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value.trim().length > 0 ? null : { required: true };
}

@Component({
  selector: 'app-documento-ocr',
  standalone: true,
  imports: [
    DatePipe,
    DecimalPipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './documento-ocr.component.html',
  styleUrl: './documento-ocr.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoOcrComponent {
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly ocrService = inject(OcrService);
  private readonly notification = inject(NotificationService);

  private activeRequestSub: Subscription | null = null;
  private pollTimerSub: Subscription | null = null;
  private pollAttempts = 0;

  readonly documentoId = input.required<number>();
  readonly versiones = input<DocumentoVersionResponse[]>([]);
  readonly selectedVersionId = input<number | null>(null);
  readonly canEdit = input<boolean>(false);

  protected readonly loading = signal(false);
  protected readonly reprocessing = signal(false);
  protected readonly savingCorrection = signal(false);
  protected readonly editing = signal(false);
  protected readonly notFound = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly pollingLimitReached = signal(false);

  protected readonly activeVersionId = signal<number | null>(null);
  protected readonly ocr = signal<OcrResultadoResponse | null>(null);

  protected readonly versionProcesadaNumero = computed(() => {
    const verId = this.ocr()?.versionId ?? this.activeVersionId();
    const match = this.versiones().find((v) => v.id === verId);
    return match?.numeroVersion ?? null;
  });

  protected readonly isProcessingActive = computed(() => {
    const estado = this.ocr()?.estado;
    return estado === 'PENDIENTE' || estado === 'PROCESANDO';
  });

  protected readonly editForm = this.fb.nonNullable.group({
    textoCorregido: ['', [nonBlankValidator]],
  });

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.stopPolling();
      this.activeRequestSub?.unsubscribe();
    });

    effect(() => {
      const docId = this.documentoId();
      const versions = this.versiones();
      const externalVersionId = this.selectedVersionId();
      const targetVersionId =
        externalVersionId ?? versions.find((v) => v.esActual)?.id ?? versions[0]?.id ?? null;

      untracked(() => {
        this.editing.set(false);
        this.activeVersionId.set(targetVersionId);
        this.pollAttempts = 0;
        this.pollingLimitReached.set(false);
        this.cargarOcr(docId, targetVersionId, false);
      });
    });
  }

  protected seleccionarVersion(versionId: number): void {
    this.editing.set(false);
    this.activeVersionId.set(versionId);
    this.pollAttempts = 0;
    this.pollingLimitReached.set(false);
    this.cargarOcr(this.documentoId(), versionId, false);
  }

  protected refrescar(): void {
    this.pollAttempts = 0;
    this.pollingLimitReached.set(false);
    this.cargarOcr(this.documentoId(), this.activeVersionId(), false);
  }

  protected iniciarCorreccion(): void {
    const current = this.ocr();
    if (!current || !this.canEdit() || this.isProcessingActive()) {
      return;
    }
    this.editForm.reset({
      textoCorregido: current.textoCorregido ?? current.textoExtraido ?? '',
    });
    this.editing.set(true);
  }

  protected cancelarCorreccion(): void {
    this.editing.set(false);
  }

  protected guardarCorreccion(): void {
    const current = this.ocr();
    if (!current || !this.canEdit() || this.savingCorrection()) {
      return;
    }
    if (this.editForm.invalid) {
      this.editForm.markAllAsTouched();
      return;
    }

    const textoCorregido = this.editForm.controls.textoCorregido.value.trim();
    const versionId = this.activeVersionId() ?? current.versionId;

    this.savingCorrection.set(true);
    this.ocrService
      .guardarCorreccion(this.documentoId(), versionId, { textoCorregido })
      .pipe(finalize(() => this.savingCorrection.set(false)))
      .subscribe({
        next: (updated) => {
          this.ocr.set(updated);
          this.editing.set(false);
          this.notification.success('Corrección guardada');
        },
        error: () => {
          // httpErrorInterceptor notifica errores del servidor
        },
      });
  }

  protected reprocesar(): void {
    if (!this.canEdit() || this.reprocessing() || this.isProcessingActive()) {
      return;
    }
    const versionId = this.activeVersionId() ?? this.ocr()?.versionId;
    if (!versionId) {
      return;
    }

    this.stopPolling();
    this.editing.set(false);
    this.reprocessing.set(true);
    this.pollAttempts = 0;
    this.pollingLimitReached.set(false);

    this.ocrService
      .reprocesarVersion(this.documentoId(), versionId)
      .pipe(finalize(() => this.reprocessing.set(false)))
      .subscribe({
        next: (res) => {
          this.notFound.set(false);
          this.errorMessage.set(null);
          this.ocr.set(res);
          this.notification.success('Reprocesamiento solicitado');
          if (res.estado === 'PENDIENTE' || res.estado === 'PROCESANDO') {
            this.scheduleNextPoll(this.documentoId(), versionId);
          }
        },
        error: () => {
          // httpErrorInterceptor notifica errores del servidor
        },
      });
  }

  protected estadoVariant(estado: EstadoOcr): StatusBadgeVariant {
    switch (estado) {
      case 'COMPLETADO':
        return 'success';
      case 'ERROR':
        return 'error';
      case 'PROCESANDO':
        return 'info';
      case 'PENDIENTE':
        return 'warning';
    }
  }

  protected metodoLabel(metodo: MetodoExtraccionOcr): string {
    switch (metodo) {
      case 'TEXTO_NATIVO':
        return 'Texto nativo';
      case 'OCR_TESSERACT':
        return 'OCR Tesseract';
      case 'MIXTO':
        return 'Mixto';
      case 'NINGUNO':
        return 'Ninguno';
    }
  }

  private cargarOcr(docId: number, versionId: number | null, silent: boolean): void {
    this.stopPolling();
    this.activeRequestSub?.unsubscribe();

    if (!silent) {
      this.loading.set(true);
      this.errorMessage.set(null);
      this.notFound.set(false);
    }

    const request$ = versionId
      ? this.ocrService.obtenerOcrPorVersion(docId, versionId, { skipErrorToast: true })
      : this.ocrService.obtenerOcrActual(docId, { skipErrorToast: true });

    this.activeRequestSub = request$
      .pipe(
        finalize(() => {
          if (!silent) {
            this.loading.set(false);
          }
        }),
      )
      .subscribe({
        next: (res) => {
          this.notFound.set(false);
          this.errorMessage.set(null);
          this.ocr.set(res);
          this.activeVersionId.set(res.versionId);

          if (res.estado === 'PENDIENTE' || res.estado === 'PROCESANDO') {
            if (this.pollAttempts < MAX_POLL_ATTEMPTS) {
              this.scheduleNextPoll(docId, res.versionId);
            } else {
              this.pollingLimitReached.set(true);
            }
          } else {
            this.pollingLimitReached.set(false);
          }
        },
        error: (error: unknown) => {
          if (silent) {
            return;
          }
          this.ocr.set(null);
          if (error instanceof HttpErrorResponse && error.status === 404) {
            this.notFound.set(true);
            return;
          }
          this.errorMessage.set(this.resolveError(error));
        },
      });
  }

  private scheduleNextPoll(docId: number, versionId: number): void {
    this.stopPolling();
    this.pollTimerSub = timer(POLL_INTERVAL_MS).subscribe(() => {
      this.pollAttempts += 1;
      this.cargarOcr(docId, versionId, true);
    });
  }

  private stopPolling(): void {
    this.pollTimerSub?.unsubscribe();
    this.pollTimerSub = null;
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) {
        return 'Sin autorización para consultar el resultado OCR.';
      }
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message) {
        return apiErr.message;
      }
    }
    return 'No se pudo consultar el resultado OCR.';
  }
}
