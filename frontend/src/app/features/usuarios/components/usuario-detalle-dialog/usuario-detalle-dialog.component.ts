import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { finalize } from 'rxjs';
import { RolCodigo, UsuarioResponse } from '../../../../core/models';
import { UsuarioService } from '../../../../core/services/usuario.service';
import { EmptyStateComponent, LoadingStateComponent, StatusBadgeComponent } from '../../../../shared';

export interface UsuarioDetalleDialogData {
  usuarioId: number;
}

const ROLE_LABELS: Record<RolCodigo, string> = {
  ADMIN_TI: 'Administrador TI',
  RESPONSABLE_AREA: 'Responsable de área',
  EMPLEADO: 'Empleado',
};

@Component({
  selector: 'app-usuario-detalle-dialog',
  standalone: true,
  imports: [
    DatePipe,
    MatButtonModule,
    MatDialogModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
  ],
  templateUrl: './usuario-detalle-dialog.component.html',
  styleUrl: './usuario-detalle-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsuarioDetalleDialogComponent implements OnInit {
  private readonly data = inject<UsuarioDetalleDialogData>(MAT_DIALOG_DATA);
  private readonly usuarioService = inject(UsuarioService);

  protected readonly loading = signal(true);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly usuario = signal<UsuarioResponse | null>(null);

  ngOnInit(): void {
    this.cargar();
  }

  protected cargar(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    this.usuarioService
      .obtenerPorId(this.data.usuarioId)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (user) => this.usuario.set(user),
        error: () => this.errorMessage.set('No se pudo consultar la información del usuario.'),
      });
  }

  protected formatRoles(roles: readonly RolCodigo[]): string {
    return roles.map((rol) => ROLE_LABELS[rol] ?? rol).join(', ');
  }
}
