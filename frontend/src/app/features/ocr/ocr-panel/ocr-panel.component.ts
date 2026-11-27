import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  inject,
  signal,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { DocumentoResponse, OcrStatusResponse } from '../../../core/models';
import { DocumentoService } from '../../../core/services/documento.service';
import { OcrService } from '../../../core/services/ocr.service';
import {
  EmptyStateComponent,
  LoadingStateComponent,
} from '../../../shared';

@Component({
  selector: 'app-ocr-panel',
  standalone: true,
  imports: [
    DatePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatPaginatorModule,
    MatTableModule,
    LoadingStateComponent,
    EmptyStateComponent,
  ],
  templateUrl: './ocr-panel.component.html',
  styleUrl: './ocr-panel.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OcrPanelComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly ocrService = inject(OcrService);
  private readonly documentoService = inject(DocumentoService);

  protected readonly loadingStatus = signal(true);
  protected readonly loadingDocs = signal(true);
  protected readonly statusError = signal<string | null>(null);
  protected readonly docsError = signal<string | null>(null);

  protected readonly ocrStatus = signal<OcrStatusResponse | null>(null);
  protected readonly documentos = signal<DocumentoResponse[]>([]);
  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);
  protected readonly activeFilter = signal('');

  protected readonly displayedColumns = [
    'codigo',
    'nombre',
    'departamento',
    'versionActual',
    'fechaDocumento',
    'acciones',
  ];

  protected readonly filterForm = this.fb.nonNullable.group({
    termino: [''],
  });

  ngOnInit(): void {
    this.recargarEstado();
    this.cargarDocumentos();
  }

  protected actualizar(): void {
    this.recargarEstado();
    this.cargarDocumentos();
  }

  protected recargarEstado(): void {
    this.loadingStatus.set(true);
    this.statusError.set(null);

    this.ocrService
      .obtenerEstado()
      .pipe(finalize(() => this.loadingStatus.set(false)))
      .subscribe({
        next: (status) => {
          this.ocrStatus.set(status);
        },
        error: (error: unknown) => {
          this.statusError.set(this.resolveStatusError(error));
        },
      });
  }

  protected aplicarFiltro(): void {
    this.activeFilter.set(this.filterForm.controls.termino.value.trim());
    this.pageIndex.set(0);
    this.cargarDocumentos();
  }

  protected limpiarFiltro(): void {
    this.filterForm.reset({ termino: '' });
    this.activeFilter.set('');
    this.pageIndex.set(0);
    this.cargarDocumentos();
  }

  protected onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.cargarDocumentos();
  }

  protected cargarDocumentos(): void {
    this.loadingDocs.set(true);
    this.docsError.set(null);

    const query = {
      page: this.pageIndex(),
      size: this.pageSize(),
      sort: 'actualizadoEn,desc',
    };

    const term = this.activeFilter();
    const request$ = term
      ? this.documentoService.buscar(
          /^DOC-/i.test(term) ? { codigo: term } : { nombre: term },
          query,
        )
      : this.documentoService.listar(query);

    request$
      .pipe(finalize(() => this.loadingDocs.set(false)))
      .subscribe({
        next: (res) => {
          this.documentos.set(res.content);
          this.totalElements.set(res.totalElements);
        },
        error: (error: unknown) => {
          this.docsError.set(this.resolveDocsError(error));
        },
      });
  }

  private resolveStatusError(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 403) {
      return 'Sin autorización para consultar el estado del motor OCR.';
    }
    return 'No se pudo consultar el estado OCR.';
  }

  private resolveDocsError(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 0) {
      return 'No se pudo conectar con el servidor.';
    }
    return 'No se pudieron cargar los documentos.';
  }
}
