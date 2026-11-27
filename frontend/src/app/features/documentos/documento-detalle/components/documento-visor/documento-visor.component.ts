import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Subscription } from 'rxjs';
import { ApiError, DocumentoVersionResponse } from '../../../../../core/models';
import { DocumentoService } from '../../../../../core/services/documento.service';
import { EmptyStateComponent, LoadingStateComponent } from '../../../../../shared';

type PreviewKind = 'pdf' | 'image' | 'unsupported';

const IMAGE_MIME_PREVIEW = new Set(['image/jpeg', 'image/png']);

export function resolvePreviewKind(version: DocumentoVersionResponse | null): PreviewKind {
  if (!version) {
    return 'unsupported';
  }
  const mime = version.tipoMime.toLowerCase();
  if (mime === 'application/pdf') {
    return 'pdf';
  }
  if (IMAGE_MIME_PREVIEW.has(mime)) {
    return 'image';
  }
  return 'unsupported';
}

@Component({
  selector: 'app-documento-visor',
  standalone: true,
  imports: [MatButtonModule, MatIconModule, LoadingStateComponent, EmptyStateComponent],
  templateUrl: './documento-visor.component.html',
  styleUrl: './documento-visor.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoVisorComponent {
  private readonly documentoService = inject(DocumentoService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly destroyRef = inject(DestroyRef);

  private activeSub: Subscription | null = null;
  private currentObjectUrl: string | null = null;

  readonly documentoId = input.required<number>();
  readonly version = input<DocumentoVersionResponse | null>(null);

  readonly downloadRequested = output<DocumentoVersionResponse>();

  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly safeUrl = signal<SafeResourceUrl | null>(null);
  protected readonly previewKind = computed(() => resolvePreviewKind(this.version()));

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.activeSub?.unsubscribe();
      this.revokeObjectUrl();
    });

    effect(() => {
      const docId = this.documentoId();
      const ver = this.version();
      this.cargarPrevisualizacion(docId, ver);
    });
  }

  protected onDownload(): void {
    const ver = this.version();
    if (ver) {
      this.downloadRequested.emit(ver);
    }
  }

  protected onImageLoadError(): void {
    this.revokeObjectUrl();
    this.errorMessage.set('No se pudo renderizar la imagen.');
  }

  private cargarPrevisualizacion(docId: number, ver: DocumentoVersionResponse | null): void {
    this.activeSub?.unsubscribe();
    this.revokeObjectUrl();
    this.errorMessage.set(null);

    if (!ver) {
      this.loading.set(false);
      return;
    }

    if (resolvePreviewKind(ver) === 'unsupported') {
      this.loading.set(false);
      return;
    }

    this.loading.set(true);
    this.activeSub = this.documentoService
      .obtenerArchivo(docId, { versionId: ver.id, preview: true })
      .subscribe({
        next: (response) => {
          this.loading.set(false);
          const blob = response.body;
          if (!blob || blob.size === 0) {
            this.errorMessage.set('El archivo está vacío o no pudo cargarse.');
            return;
          }
          const objectUrl = URL.createObjectURL(blob);
          this.currentObjectUrl = objectUrl;
          this.safeUrl.set(this.sanitizer.bypassSecurityTrustResourceUrl(objectUrl));
        },
        error: (error: unknown) => {
          this.loading.set(false);
          this.errorMessage.set(this.resolveError(error));
        },
      });
  }

  private revokeObjectUrl(): void {
    if (this.currentObjectUrl) {
      URL.revokeObjectURL(this.currentObjectUrl);
      this.currentObjectUrl = null;
    }
    this.safeUrl.set(null);
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) {
        return 'Sin autorización para visualizar este archivo.';
      }
      if (error.status === 404) {
        return 'Archivo no encontrado.';
      }
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message) {
        return apiErr.message;
      }
    }
    return 'No se pudo cargar la vista previa.';
  }
}
