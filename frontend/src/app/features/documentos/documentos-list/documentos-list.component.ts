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
import { Router, RouterLink } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import {
  CategoriaResponse,
  DepartamentoResponse,
  DocumentoFiltroRequest,
  DocumentoResponse,
  EstadoDocumento,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { CatalogoService } from '../../../core/services/catalogo.service';
import { DocumentoService } from '../../../core/services/documento.service';
import {
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
} from '../../../shared';

const SORT_FIELD_MAP: Record<string, string> = {
  codigo: 'codigo',
  nombre: 'nombre',
  categoria: 'categoria.nombre',
  departamento: 'departamento.nombre',
  fechaDocumento: 'fechaDocumento',
  estado: 'estado',
};

@Component({
  selector: 'app-documentos-list',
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
  templateUrl: './documentos-list.component.html',
  styleUrl: './documentos-list.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentosListComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly documentoService = inject(DocumentoService);
  private readonly catalogoService = inject(CatalogoService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly loading = signal(true);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly documentos = signal<DocumentoResponse[]>([]);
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
    'estado',
    'acciones',
  ];

  protected readonly isAdminOrManager = computed(() =>
    this.authService.hasAnyRole(['ADMIN_TI', 'RESPONSABLE_AREA']),
  );
  protected readonly canUpload = this.authService.canUploadDocuments;
  protected readonly hasActiveFilters = signal(false);

  protected readonly filterForm = this.fb.group({
    termino: [''],
    categoriaId: [null as number | null],
    departamentoId: [null as number | null],
    estado: [null as EstadoDocumento | null],
    fechaDesde: [''],
    fechaHasta: [''],
  });

  ngOnInit(): void {
    this.cargarCatalogos();
    this.cargarDocumentos();
  }

  protected aplicarFiltros(): void {
    this.pageIndex.set(0);
    this.hasActiveFilters.set(this.checkFiltersActive());
    this.cargarDocumentos();
  }

  protected limpiarFiltros(): void {
    this.filterForm.reset({
      termino: '',
      categoriaId: null,
      departamentoId: null,
      estado: null,
      fechaDesde: '',
      fechaHasta: '',
    });
    this.pageIndex.set(0);
    this.hasActiveFilters.set(false);
    this.cargarDocumentos();
  }

  protected onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.cargarDocumentos();
  }

  protected onSortChange(sort: Sort): void {
    if (!sort.active || !sort.direction) {
      this.sortParam.set('creadoEn,desc');
    } else {
      const mapped = SORT_FIELD_MAP[sort.active] ?? sort.active;
      this.sortParam.set(`${mapped},${sort.direction}`);
    }
    this.pageIndex.set(0);
    this.cargarDocumentos();
  }

  protected irARegistrar(): void {
    void this.router.navigate(['/documentos/nuevo']);
  }

  protected cargarDocumentos(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    const query = {
      page: this.pageIndex(),
      size: this.pageSize(),
      sort: this.sortParam(),
    };
    const filtro = this.buildFiltro();
    const request$ = filtro
      ? this.documentoService.buscar(filtro, query)
      : this.documentoService.listar(query);

    request$
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.documentos.set(res.content);
          this.totalElements.set(res.totalElements);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveError(error));
        },
      });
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

  private buildFiltro(): DocumentoFiltroRequest | null {
    if (!this.checkFiltersActive()) {
      return null;
    }

    const raw = this.filterForm.getRawValue();
    const termino = raw.termino?.trim() ?? '';
    const isCodeSearch = /^DOC-/i.test(termino);

    return {
      codigo: isCodeSearch ? termino : undefined,
      nombre: !isCodeSearch && termino ? termino : undefined,
      categoriaId: raw.categoriaId ?? undefined,
      departamentoId: this.isAdminOrManager() ? raw.departamentoId ?? undefined : undefined,
      estado: raw.estado ?? undefined,
      fechaDesde: raw.fechaDesde || undefined,
      fechaHasta: raw.fechaHasta || undefined,
    };
  }

  private checkFiltersActive(): boolean {
    const raw = this.filterForm.getRawValue();
    return Boolean(
      raw.termino?.trim() ||
        raw.categoriaId ||
        (this.isAdminOrManager() && raw.departamentoId) ||
        raw.estado ||
        raw.fechaDesde ||
        raw.fechaHasta,
    );
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 0) {
      return 'No se pudo conectar con el servidor.';
    }
    return 'No se pudieron cargar los documentos.';
  }
}
