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
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { catchError, finalize, of } from 'rxjs';
import {
  ApiError,
  DepartamentoResponse,
  RolCodigo,
  UsuarioResponse,
} from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { DepartamentoService } from '../../core/services/departamento.service';
import { NotificationService } from '../../core/services/notification.service';
import { UsuarioService } from '../../core/services/usuario.service';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
} from '../../shared';
import { UsuarioDetalleDialogComponent } from './components/usuario-detalle-dialog/usuario-detalle-dialog.component';
import {
  UsuarioFormDialogComponent,
  UsuarioFormDialogData,
} from './components/usuario-form-dialog/usuario-form-dialog.component';

const ROLE_LABELS: Record<RolCodigo, string> = {
  ADMIN_TI: 'Administrador TI',
  RESPONSABLE_AREA: 'Responsable de área',
  EMPLEADO: 'Empleado',
};

const SORT_MAP: Record<string, string> = {
  nombre: 'nombres',
  username: 'username',
  departamento: 'departamento.nombre',
  estado: 'activo',
};

@Component({
  selector: 'app-usuarios',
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
    MatSortModule,
    MatTableModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './usuarios.component.html',
  styleUrl: './usuarios.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsuariosComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly usuarioService = inject(UsuarioService);
  private readonly departamentoService = inject(DepartamentoService);
  private readonly authService = inject(AuthService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);

  protected readonly loading = signal(true);
  protected readonly togglingId = signal<number | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly usuarios = signal<UsuarioResponse[]>([]);
  protected readonly departamentos = signal<DepartamentoResponse[]>([]);
  protected readonly searchTerm = signal('');

  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly sortParam = signal('username,asc');

  protected readonly currentUserId = computed(() => this.authService.user()?.id ?? null);

  protected readonly filteredUsuarios = computed(() => {
    const term = this.searchTerm().trim().toLowerCase();
    const list = this.usuarios();
    if (!term) {
      return list;
    }
    return list.filter((u) => {
      const fullName = `${u.nombres} ${u.apellidos}`.toLowerCase();
      return (
        fullName.includes(term) ||
        u.username.toLowerCase().includes(term) ||
        u.email.toLowerCase().includes(term)
      );
    });
  });

  protected readonly displayedColumns = [
    'nombre',
    'username',
    'departamento',
    'roles',
    'estado',
    'acciones',
  ];

  protected readonly filterForm = this.fb.nonNullable.group({
    termino: [''],
    departamentoId: [null as number | null],
  });

  ngOnInit(): void {
    this.cargarDepartamentos();
    this.cargarUsuarios();
  }

  protected onSearchInput(): void {
    this.searchTerm.set(this.filterForm.controls.termino.value);
  }

  protected onDepartamentoChange(): void {
    this.pageIndex.set(0);
    this.cargarUsuarios();
  }

  protected limpiarFiltros(): void {
    this.filterForm.reset({ termino: '', departamentoId: null });
    this.searchTerm.set('');
    this.pageIndex.set(0);
    this.cargarUsuarios();
  }

  protected onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.cargarUsuarios();
  }

  protected onSortChange(sort: Sort): void {
    if (!sort.active || !sort.direction) {
      this.sortParam.set('username,asc');
    } else {
      const mapped = SORT_MAP[sort.active] ?? sort.active;
      this.sortParam.set(`${mapped},${sort.direction}`);
    }
    this.pageIndex.set(0);
    this.cargarUsuarios();
  }

  protected abrirCrear(): void {
    const dialogData: UsuarioFormDialogData = {
      mode: 'create',
      departamentos: this.departamentos(),
      isSelf: false,
    };

    this.dialog
      .open(UsuarioFormDialogComponent, { data: dialogData, width: '560px' })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.cargarUsuarios();
        }
      });
  }

  protected abrirEditar(usuario: UsuarioResponse): void {
    const dialogData: UsuarioFormDialogData = {
      mode: 'edit',
      usuario,
      departamentos: this.departamentos(),
      isSelf: usuario.id === this.currentUserId(),
    };

    this.dialog
      .open(UsuarioFormDialogComponent, { data: dialogData, width: '560px' })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.cargarUsuarios();
        }
      });
  }

  protected abrirDetalle(usuario: UsuarioResponse): void {
    this.dialog.open(UsuarioDetalleDialogComponent, {
      data: { usuarioId: usuario.id },
      width: '480px',
    });
  }

  protected toggleEstado(usuario: UsuarioResponse): void {
    if (this.togglingId() !== null || usuario.id === this.currentUserId()) {
      return;
    }

    const nuevoEstado = !usuario.activo;
    if (!nuevoEstado) {
      const dialogData: ConfirmDialogData = {
        title: 'Desactivar usuario',
        message: `¿Desactivar la cuenta de ${usuario.username}?`,
        confirmText: 'Desactivar',
        cancelText: 'Cancelar',
        tone: 'warning',
        icon: 'person_off',
      };

      this.dialog
        .open(ConfirmDialogComponent, { data: dialogData, width: '400px' })
        .afterClosed()
        .subscribe((confirmed) => {
          if (confirmed) {
            this.ejecutarCambioEstado(usuario.id, false);
          }
        });
      return;
    }

    this.ejecutarCambioEstado(usuario.id, true);
  }

  protected formatRoles(roles: readonly RolCodigo[]): string {
    return roles.map((rol) => ROLE_LABELS[rol] ?? rol).join(', ');
  }

  protected cargarUsuarios(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    this.usuarioService
      .listar({
        departamentoId: this.filterForm.controls.departamentoId.value,
        page: this.pageIndex(),
        size: this.pageSize(),
        sort: this.sortParam(),
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (res) => {
          this.usuarios.set(res.content);
          this.totalElements.set(res.totalElements);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveError(error));
        },
      });
  }

  private ejecutarCambioEstado(id: number, activo: boolean): void {
    this.togglingId.set(id);
    this.usuarioService
      .cambiarEstado(id, activo)
      .pipe(finalize(() => this.togglingId.set(null)))
      .subscribe({
        next: (updated) => {
          this.usuarios.update((list) => list.map((u) => (u.id === updated.id ? updated : u)));
          this.notification.success(activo ? 'Usuario activado' : 'Usuario desactivado');
        },
        error: () => {
          // httpErrorInterceptor notifica errores HTTP del servidor
        },
      });
  }

  private cargarDepartamentos(): void {
    this.departamentoService
      .listar(false)
      .pipe(catchError(() => of([] as DepartamentoResponse[])))
      .subscribe((deps) => this.departamentos.set(deps));
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) {
        return 'Sin autorización para administrar usuarios.';
      }
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message?.trim()) {
        return apiErr.message.trim();
      }
    }
    return 'No se pudieron cargar los usuarios.';
  }
}
