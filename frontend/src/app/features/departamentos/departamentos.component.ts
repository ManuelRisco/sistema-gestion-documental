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
import { ApiError, DepartamentoResponse } from '../../core/models';
import { DepartamentoService } from '../../core/services/departamento.service';
import { NotificationService } from '../../core/services/notification.service';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
} from '../../shared';
import {
  DepartamentoFormDialogComponent,
  DepartamentoFormDialogData,
} from './components/departamento-form-dialog/departamento-form-dialog.component';

type EstadoFiltro = 'TODOS' | 'ACTIVOS' | 'INACTIVOS';

@Component({
  selector: 'app-departamentos',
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
  templateUrl: './departamentos.component.html',
  styleUrl: './departamentos.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DepartamentosComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly departamentoService = inject(DepartamentoService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);

  protected readonly loading = signal(true);
  protected readonly togglingId = signal<number | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly departamentos = signal<DepartamentoResponse[]>([]);

  protected readonly searchTerm = signal('');
  protected readonly estadoFiltro = signal<EstadoFiltro>('TODOS');
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);

  protected readonly filteredDepartamentos = computed(() => {
    const term = this.searchTerm().trim().toLowerCase();
    const estado = this.estadoFiltro();

    return this.departamentos().filter((dep) => {
      if (estado === 'ACTIVOS' && !dep.activo) {
        return false;
      }
      if (estado === 'INACTIVOS' && dep.activo) {
        return false;
      }
      if (!term) {
        return true;
      }
      return (
        dep.codigo.toLowerCase().includes(term) ||
        dep.nombre.toLowerCase().includes(term)
      );
    });
  });

  protected readonly pagedDepartamentos = computed(() => {
    const list = this.filteredDepartamentos();
    const start = this.pageIndex() * this.pageSize();
    return list.slice(start, start + this.pageSize());
  });

  protected readonly displayedColumns = ['codigo', 'nombre', 'estado', 'acciones'];

  protected readonly filterForm = this.fb.nonNullable.group({
    termino: [''],
    estado: ['TODOS' as EstadoFiltro],
  });

  ngOnInit(): void {
    this.cargarDepartamentos();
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
    const data: DepartamentoFormDialogData = { mode: 'create' };
    this.dialog
      .open(DepartamentoFormDialogComponent, { data, width: '440px' })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.cargarDepartamentos();
        }
      });
  }

  protected abrirEditar(departamento: DepartamentoResponse): void {
    const data: DepartamentoFormDialogData = { mode: 'edit', departamento };
    this.dialog
      .open(DepartamentoFormDialogComponent, { data, width: '440px' })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.cargarDepartamentos();
        }
      });
  }

  protected toggleEstado(departamento: DepartamentoResponse): void {
    if (this.togglingId() !== null) {
      return;
    }
    const nuevoEstado = !departamento.activo;

    if (!nuevoEstado) {
      const dialogData: ConfirmDialogData = {
        title: 'Desactivar departamento',
        message: `¿Desactivar el departamento ${departamento.nombre}?`,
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
            this.ejecutarCambioEstado(departamento.id, false);
          }
        });
      return;
    }

    this.ejecutarCambioEstado(departamento.id, true);
  }

  protected cargarDepartamentos(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    this.departamentoService
      .listar(false)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (deps) => this.departamentos.set(deps),
        error: (error: unknown) => this.errorMessage.set(this.resolveError(error)),
      });
  }

  private ejecutarCambioEstado(id: number, activo: boolean): void {
    this.togglingId.set(id);
    this.departamentoService
      .cambiarEstado(id, activo)
      .pipe(finalize(() => this.togglingId.set(null)))
      .subscribe({
        next: (updated) => {
          this.departamentos.update((list) =>
            list.map((dep) => (dep.id === updated.id ? updated : dep)),
          );
          this.notification.success(
            activo ? 'Departamento activado' : 'Departamento desactivado',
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
        return 'Sin autorización para administrar departamentos.';
      }
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message?.trim()) {
        return apiErr.message.trim();
      }
    }
    return 'No se pudieron cargar los departamentos.';
  }
}
