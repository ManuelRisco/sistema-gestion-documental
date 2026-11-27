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
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { finalize } from 'rxjs';
import { ApiError, CategoriaResponse } from '../../core/models';
import { CategoriaService } from '../../core/services/categoria.service';
import { NotificationService } from '../../core/services/notification.service';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
} from '../../shared';
import {
  CategoriaFormDialogComponent,
  CategoriaFormDialogData,
} from './components/categoria-form-dialog/categoria-form-dialog.component';

type EstadoFiltro = 'TODOS' | 'ACTIVOS' | 'INACTIVOS';

@Component({
  selector: 'app-categorias',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatPaginatorModule,
    MatSelectModule,
    MatTableModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './categorias.component.html',
  styleUrl: './categorias.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoriasComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly categoriaService = inject(CategoriaService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);

  protected readonly loading = signal(true);
  protected readonly togglingId = signal<number | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly categorias = signal<CategoriaResponse[]>([]);

  protected readonly searchTerm = signal('');
  protected readonly estadoFiltro = signal<EstadoFiltro>('TODOS');
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);

  protected readonly filteredCategorias = computed(() => {
    const term = this.searchTerm().trim().toLowerCase();
    const estado = this.estadoFiltro();

    return this.categorias().filter((cat) => {
      if (estado === 'ACTIVOS' && !cat.activo) {
        return false;
      }
      if (estado === 'INACTIVOS' && cat.activo) {
        return false;
      }
      if (!term) {
        return true;
      }
      return (
        cat.codigo.toLowerCase().includes(term) ||
        cat.nombre.toLowerCase().includes(term) ||
        (cat.descripcion?.toLowerCase().includes(term) ?? false)
      );
    });
  });

  protected readonly pagedCategorias = computed(() => {
    const list = this.filteredCategorias();
    const start = this.pageIndex() * this.pageSize();
    return list.slice(start, start + this.pageSize());
  });

  protected readonly displayedColumns = ['codigo', 'nombre', 'descripcion', 'estado', 'acciones'];

  protected readonly filterForm = this.fb.nonNullable.group({
    termino: [''],
    estado: ['TODOS' as EstadoFiltro],
  });

  ngOnInit(): void {
    this.cargarCategorias();
  }

  protected onSearchChange(): void {
    this.searchTerm.set(this.filterForm.controls.termino.value);
    this.pageIndex.set(0);
  }

  protected onEstadoChange(): void {
    this.estadoFiltro.set(this.filterForm.controls.estado.value);
    this.pageIndex.set(0);
  }

  protected limpiarFiltros(): void {
    this.filterForm.reset({ termino: '', estado: 'TODOS' });
    this.searchTerm.set('');
    this.estadoFiltro.set('TODOS');
    this.pageIndex.set(0);
  }

  protected onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
  }

  protected abrirCrear(): void {
    const data: CategoriaFormDialogData = { mode: 'create' };
    this.dialog
      .open(CategoriaFormDialogComponent, { data, width: '440px' })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.cargarCategorias();
        }
      });
  }

  protected abrirEditar(categoria: CategoriaResponse): void {
    const data: CategoriaFormDialogData = { mode: 'edit', categoria };
    this.dialog
      .open(CategoriaFormDialogComponent, { data, width: '440px' })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.cargarCategorias();
        }
      });
  }

  protected toggleEstado(categoria: CategoriaResponse): void {
    if (this.togglingId() !== null) {
      return;
    }
    const nuevoEstado = !categoria.activo;

    if (!nuevoEstado) {
      const dialogData: ConfirmDialogData = {
        title: 'Desactivar categoría',
        message: `¿Desactivar la categoría ${categoria.nombre}?`,
        confirmText: 'Desactivar',
        cancelText: 'Cancelar',
        tone: 'warning',
        icon: 'block',
      };

      this.dialog
        .open(ConfirmDialogComponent, { data: dialogData, width: '400px' })
        .afterClosed()
        .subscribe((confirmed) => {
          if (confirmed) {
            this.ejecutarCambioEstado(categoria.id, false);
          }
        });
      return;
    }

    this.ejecutarCambioEstado(categoria.id, true);
  }

  protected cargarCategorias(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    this.categoriaService
      .listar(false)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (cats) => this.categorias.set(cats),
        error: (error: unknown) => this.errorMessage.set(this.resolveError(error)),
      });
  }

  private ejecutarCambioEstado(id: number, activo: boolean): void {
    this.togglingId.set(id);
    this.categoriaService
      .cambiarEstado(id, activo)
      .pipe(finalize(() => this.togglingId.set(null)))
      .subscribe({
        next: (updated) => {
          this.categorias.update((list) =>
            list.map((cat) => (cat.id === updated.id ? updated : cat)),
          );
          this.notification.success(
            activo ? 'Categoría activada' : 'Categoría desactivada',
          );
        },
        error: () => {
          // httpErrorInterceptor notifica errores HTTP del servidor
        },
      });
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) {
        return 'Sin autorización para administrar categorías.';
      }
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message?.trim()) {
        return apiErr.message.trim();
      }
    }
    return 'No se pudieron cargar las categorías.';
  }
}
