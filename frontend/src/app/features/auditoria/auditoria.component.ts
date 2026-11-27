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
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { catchError, finalize, of } from 'rxjs';
import {
  ApiError,
  AuditoriaFiltroParams,
  AuditoriaResponse,
  UsuarioResponse,
} from '../../core/models';
import { AuditoriaService } from '../../core/services/auditoria.service';
import { UsuarioService } from '../../core/services/usuario.service';
import {
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
} from '../../shared';
import {
  AUDIT_ACTION_OPTIONS,
  formatAuditAction,
  summarizeAuditoriaDetalles,
} from './auditoria.utils';
import { AuditoriaDetalleDialogComponent } from './components/auditoria-detalle-dialog/auditoria-detalle-dialog.component';

const SORT_MAP: Record<string, string> = {
  fechaEvento: 'fechaEvento',
  accion: 'accion',
};

interface ActiveAuditFilters {
  usuarioId: number | null;
  accion: string | null;
  fechaDesde: string;
  fechaHasta: string;
}

@Component({
  selector: 'app-auditoria',
  standalone: true,
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatSelectModule,
    MatSortModule,
    MatTableModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './auditoria.component.html',
  styleUrl: './auditoria.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditoriaComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly auditoriaService = inject(AuditoriaService);
  private readonly usuarioService = inject(UsuarioService);
  private readonly dialog = inject(MatDialog);

  protected readonly loading = signal(true);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly filterError = signal<string | null>(null);

  protected readonly eventos = signal<AuditoriaResponse[]>([]);
  protected readonly usuarios = signal<UsuarioResponse[]>([]);
  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly sortParam = signal('fechaEvento,desc');

  protected readonly activeFilters = signal<ActiveAuditFilters>({
    usuarioId: null,
    accion: null,
    fechaDesde: '',
    fechaHasta: '',
  });

  protected readonly actionOptions = AUDIT_ACTION_OPTIONS;
  protected readonly displayedColumns = [
    'fechaEvento',
    'usuario',
    'accion',
    'documento',
    'detalles',
    'acciones',
  ];

  protected readonly hasActiveFilters = computed(() => {
    const f = this.activeFilters();
    return Boolean(f.usuarioId !== null || f.accion || f.fechaDesde || f.fechaHasta);
  });

  protected readonly filterForm = this.fb.group({
    usuarioId: [null as number | null],
    accion: [null as string | null],
    fechaDesde: [''],
    fechaHasta: [''],
  });

  ngOnInit(): void {
    this.cargarUsuarios();
    this.cargarEventos();
  }

  protected buscar(): void {
    const raw = this.filterForm.getRawValue();
    const fechaDesde = raw.fechaDesde?.trim() ?? '';
    const fechaHasta = raw.fechaHasta?.trim() ?? '';

    if (fechaDesde && fechaHasta && fechaDesde > fechaHasta) {
      this.filterError.set('La fecha desde no puede ser posterior a la fecha hasta.');
      return;
    }

    this.filterError.set(null);
    this.activeFilters.set({
      usuarioId: raw.usuarioId ?? null,
      accion: raw.accion ?? null,
      fechaDesde,
      fechaHasta,
    });
    this.pageIndex.set(0);
    this.cargarEventos();
  }

  protected limpiar(): void {
    this.filterForm.reset({
      usuarioId: null,
      accion: null,
      fechaDesde: '',
      fechaHasta: '',
    });
    this.filterError.set(null);
    this.activeFilters.set({
      usuarioId: null,
      accion: null,
      fechaDesde: '',
      fechaHasta: '',
    });
    this.pageIndex.set(0);
    this.cargarEventos();
  }

  protected cargarEventos(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    const active = this.activeFilters();
    const params: AuditoriaFiltroParams = {
      usuarioId: active.usuarioId,
      accion: active.accion,
      fechaDesde: active.fechaDesde || null,
      fechaHasta: active.fechaHasta || null,
      page: this.pageIndex(),
      size: this.pageSize(),
      sort: this.sortParam(),
    };

    this.auditoriaService
      .listar(params)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (response) => {
          this.eventos.set(response.content);
          this.totalElements.set(response.totalElements);
        },
        error: (err: unknown) => {
          this.errorMessage.set(this.resolveError(err, 'No se pudo cargar la bitácora de auditoría.'));
        },
      });
  }

  protected onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.cargarEventos();
  }

  protected onSortChange(sortState: Sort): void {
    if (!sortState.active || !sortState.direction) {
      this.sortParam.set('fechaEvento,desc');
    } else {
      const backendField = SORT_MAP[sortState.active] ?? 'fechaEvento';
      this.sortParam.set(`${backendField},${sortState.direction}`);
    }
    this.pageIndex.set(0);
    this.cargarEventos();
  }

  protected abrirDetalle(row: AuditoriaResponse): void {
    this.dialog.open(AuditoriaDetalleDialogComponent, {
      width: '540px',
      maxWidth: '95vw',
      data: row,
    });
  }

  protected formatAction(accion: string) {
    return formatAuditAction(accion);
  }

  protected formatDetailsSummary(row: AuditoriaResponse): string {
    return summarizeAuditoriaDetalles(row);
  }

  private cargarUsuarios(): void {
    this.usuarioService
      .listar({ page: 0, size: 200, sort: 'nombres,asc' })
      .pipe(catchError(() => of(null)))
      .subscribe((page) => {
        if (page) {
          this.usuarios.set(page.content);
        }
      });
  }

  private resolveError(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const apiMsg = (err.error as Partial<ApiError> | null)?.message;
      if (apiMsg) {
        return apiMsg;
      }
      if (err.status === 0) {
        return 'No se pudo conectar con el servidor.';
      }
    }
    return fallback;
  }
}
