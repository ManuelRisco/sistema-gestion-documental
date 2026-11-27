import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { AuditoriaResponse } from '../../../../core/models';
import { StatusBadgeComponent } from '../../../../shared';
import { formatAuditAction, parseAuditoriaDetalles } from '../../auditoria.utils';

@Component({
  selector: 'app-auditoria-detalle-dialog',
  standalone: true,
  imports: [DatePipe, MatButtonModule, MatDialogModule, StatusBadgeComponent],
  templateUrl: './auditoria-detalle-dialog.component.html',
  styleUrl: './auditoria-detalle-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditoriaDetalleDialogComponent {
  protected readonly row = inject<AuditoriaResponse>(MAT_DIALOG_DATA);

  protected readonly actionMeta = formatAuditAction(this.row.accion);
  protected readonly detalles = computed(() => parseAuditoriaDetalles(this.row.detalles));
}
