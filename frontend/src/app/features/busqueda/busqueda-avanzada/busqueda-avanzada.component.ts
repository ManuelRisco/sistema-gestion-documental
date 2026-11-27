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
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import {
  BusquedaContenidoFiltroRequest,
  CategoriaResponse,
  DepartamentoResponse,
  DocumentoBusquedaContenidoResponse,
  DocumentoFiltroRequest,
  DocumentoResponse,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { CatalogoService } from '../../../core/services/catalogo.service';
import { DocumentoService } from '../../../core/services/documento.service';
import { OcrService } from '../../../core/services/ocr.service';
import {
  EmptyStateComponent,
  HighlightSegment,
  LoadingStateComponent,
  StatusBadgeComponent,
  splitHighlightSegments,
} from '../../../shared';

export type ModoBusqueda = 'METADATOS' | 'OCR';

export interface BusquedaResultadoRow {
  id: number;
  codigo: string;
  nombre: string;
  categoriaNombre: string;
  departamentoNombre: string;
  fechaDocumento: string;
  numeroDocumento: string | null;
  rucEmisor: string | null;
  modo: ModoBusqueda;
  origenCoincidencia: string | null;
  segmentosFragmento: HighlightSegment[];
}

const SORT_FIELD_MAP: Record<string, string> = {
  codigo: 'codigo',
  nombre: 'nombre',
  categoria: 'categoria.nombre',
  departamento: 'departamento.nombre',
  fechaDocumento: 'fechaDocumento',
};

@Component({
  selector: 'app-busqueda-avanzada',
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
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './busqueda-avanzada.component.html',
  styleUrl: './busqueda-avanzada.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BusquedaAvanzadaComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly documentoService = inject(DocumentoService);
  private readonly ocrService = inject(OcrService);
  private readonly catalogoService = inject(CatalogoService);
  private readonly authService = inject(AuthService);

  protected readonly loading = signal(false);
  protected readonly hasSearched = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly infoNotice = signal<string | null>(null);
  protected readonly searchMode = signal<ModoBusqueda>('METADATOS');
  protected readonly activeContentQuery = signal('');

  protected readonly resultados = signal<BusquedaResultadoRow[]>([]);
  protected readonly categorias = signal<CategoriaResponse[]>([]);
  protected readonly departamentos = signal<DepartamentoResponse[]>([]);

  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly sortParam = signal('creadoEn,desc');

  protected readonly displayedColumns = [
    'codigo',
    'nombre',
    'categoria',
    'departamento',
    'fechaDocumento',
    'coincidencia',
    'acciones',
  ];

  protected readonly isAdminOrManager = computed(() =>
    this.authService.hasAnyRole(['ADMIN_TI', 'RESPONSABLE_AREA']),
  );

  protected readonly filterForm = this.fb.nonNullable.group({
    contenido: [''],
    nombre: [''],
    codigo: [''],
    numeroDocumento: [''],
    proveedor: [''],
    rucEmisor: [''],
    categoriaId: [null as number | null],
    departamentoId: [null as number | null],
    fechaDesde: [''],
    fechaHasta: [''],
  });

  ngOnInit(): void {
    this.cargarCatalogos();
  }

  protected buscar(): void {
    this.pageIndex.set(0);
    this.ejecutarBusqueda();
  }

  protected limpiar(): void {
    this.filterForm.reset({
      contenido: '',
      nombre: '',
      codigo: '',
      numeroDocumento: '',
      proveedor: '',
      rucEmisor: '',
      categoriaId: null,
      departamentoId: null,
      fechaDesde: '',
      fechaHasta: '',
    });
    this.pageIndex.set(0);
    this.sortParam.set('creadoEn,desc');
    this.searchMode.set('METADATOS');
    this.activeContentQuery.set('');
    this.infoNotice.set(null);
    this.errorMessage.set(null);
    this.hasSearched.set(false);
    this.resultados.set([]);
    this.totalElements.set(0);
  }

  protected onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.ejecutarBusqueda();
  }

  protected onSortChange(sort: Sort): void {
    if (this.searchMode() === 'OCR') {
      return;
    }
    if (!sort.active || !sort.direction) {
      this.sortParam.set('creadoEn,desc');
    } else {
      const mapped = SORT_FIELD_MAP[sort.active] ?? sort.active;
      this.sortParam.set(`${mapped},${sort.direction}`);
    }
    this.pageIndex.set(0);
    this.ejecutarBusqueda();
  }

  protected hasAnyInput(): boolean {
    const raw = this.filterForm.getRawValue();
    return Boolean(
      raw.contenido.trim() ||
        raw.nombre.trim() ||
        raw.codigo.trim() ||
        raw.numeroDocumento.trim() ||
        raw.proveedor.trim() ||
        raw.rucEmisor.trim() ||
        raw.categoriaId ||
        (this.isAdminOrManager() && raw.departamentoId) ||
        raw.fechaDesde ||
        raw.fechaHasta,
    );
  }

  protected origenLabel(origen: string | null): string {
    return origen === 'TEXTO_CORREGIDO' ? 'Texto corregido' : 'OCR';
  }

  protected ejecutarBusqueda(): void {
    const raw = this.filterForm.getRawValue();
    const q = raw.contenido.trim();

    this.hasSearched.set(true);
    this.loading.set(true);
    this.errorMessage.set(null);
    this.infoNotice.set(null);

    if (q) {
      this.searchMode.set('OCR');
      this.activeContentQuery.set(q);

      if (raw.nombre.trim() || raw.codigo.trim()) {
        this.infoNotice.set(
          'La búsqueda por contenido OCR aplica los filtros de número, RUC, proveedor, categoría, departamento y fechas.',
        );
      }

      const filtroContenido: BusquedaContenidoFiltroRequest = {
        q,
        departamentoId: this.isAdminOrManager() ? raw.departamentoId : undefined,
        categoriaId: raw.categoriaId,
        fechaDesde: raw.fechaDesde || undefined,
        fechaHasta: raw.fechaHasta || undefined,
        numeroDocumento: raw.numeroDocumento.trim() || undefined,
        rucEmisor: raw.rucEmisor.trim() || undefined,
        proveedor: raw.proveedor.trim() || undefined,
      };

      this.ocrService
        .buscarContenido(filtroContenido, {
          page: this.pageIndex(),
          size: this.pageSize(),
        })
        .pipe(finalize(() => this.loading.set(false)))
        .subscribe({
          next: (res) => {
            this.resultados.set(res.content.map((item) => this.mapContenidoRow(item, q)));
            this.totalElements.set(res.totalElements);
          },
          error: (error: unknown) => {
            this.errorMessage.set(this.resolveError(error));
          },
        });
      return;
    }

    this.searchMode.set('METADATOS');
    this.activeContentQuery.set('');

    const filtroMetadatos: DocumentoFiltroRequest = {
      nombre: raw.nombre.trim() || undefined,
      codigo: raw.codigo.trim() || undefined,
      numeroDocumento: raw.numeroDocumento.trim() || undefined,
      proveedor: raw.proveedor.trim() || undefined,
      rucEmisor: raw.rucEmisor.trim() || undefined,
      categoriaId: raw.categoriaId ?? undefined,
      departamentoId: this.isAdminOrManager() ? raw.departamentoId ?? undefined : undefined,
      fechaDesde: raw.fechaDesde || undefined,
      fechaHasta: raw.fechaHasta || undefined,
    };

    this.documentoService
      .buscar(filtroMetadatos, {
        page: this.pageIndex(),
        size: this.pageSize(),
        sort: this.sortParam(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.resultados.set(res.content.map((doc) => this.mapDocumentoRow(doc)));
          this.totalElements.set(res.totalElements);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveError(error));
        },
      });
  }

  private mapContenidoRow(
    item: DocumentoBusquedaContenidoResponse,
    query: string,
  ): BusquedaResultadoRow {
    return {
      id: item.documentoId,
      codigo: item.codigo,
      nombre: item.nombre,
      categoriaNombre: item.categoriaNombre,
      departamentoNombre: item.departamentoNombre,
      fechaDocumento: item.fechaDocumento,
      numeroDocumento: item.numeroDocumento,
      rucEmisor: item.rucEmisor,
      modo: 'OCR',
      origenCoincidencia: item.origenCoincidencia,
      segmentosFragmento: splitHighlightSegments(item.fragmento, query),
    };
  }

  private mapDocumentoRow(doc: DocumentoResponse): BusquedaResultadoRow {
    return {
      id: doc.id,
      codigo: doc.codigo,
      nombre: doc.nombre,
      categoriaNombre: doc.categoriaNombre,
      departamentoNombre: doc.departamentoNombre,
      fechaDocumento: doc.fechaDocumento,
      numeroDocumento: doc.numeroDocumento,
      rucEmisor: doc.rucEmisor,
      modo: 'METADATOS',
      origenCoincidencia: null,
      segmentosFragmento: [],
    };
  }

  private cargarCatalogos(): void {
    this.catalogoService
      .listarCategorias(true)
      .pipe(catchError(() => of([] as CategoriaResponse[])))
      .subscribe((cats) => this.categorias.set(cats));

    if (this.isAdminOrManager()) {
      this.catalogoService
        .listarDepartamentos(true)
        .pipe(catchError(() => of([] as DepartamentoResponse[])))
        .subscribe((deps) => this.departamentos.set(deps));
    }
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 0) {
      return 'No se pudo conectar con el servidor.';
    }
    return 'No se pudo completar la búsqueda.';
  }
}
