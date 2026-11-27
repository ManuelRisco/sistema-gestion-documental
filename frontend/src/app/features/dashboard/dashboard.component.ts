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
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { DashboardResumenResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { DashboardService } from '../../core/services/dashboard.service';
import {
  EmptyStateComponent,
  FileSizePipe,
  LoadingStateComponent,
} from '../../shared';
import { DashboardChartComponent } from './components/dashboard-chart/dashboard-chart.component';

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [
    DatePipe,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    FileSizePipe,
    LoadingStateComponent,
    EmptyStateComponent,
    DashboardChartComponent,
  ],
  templateUrl: './dashboard.component.html',
  styleUrl: './dashboard.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardComponent implements OnInit {
  private readonly dashboardService = inject(DashboardService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly loading = signal(true);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly resumen = signal<DashboardResumenResponse | null>(null);

  protected readonly displayedColumns = ['codigo', 'nombre', 'departamento', 'fecha', 'acciones'];

  protected readonly isAdminTi = computed(() => this.authService.hasAnyRole(['ADMIN_TI']));
  protected readonly isAdminOrManager = computed(() =>
    this.authService.hasAnyRole(['ADMIN_TI', 'RESPONSABLE_AREA']),
  );
  protected readonly canUpload = this.authService.canUploadDocuments;

  ngOnInit(): void {
    this.cargarResumen();
  }

  protected cargarResumen(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    this.dashboardService
      .obtenerResumen()
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (data) => {
          this.resumen.set(data);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveErrorMessage(error));
        },
      });
  }

  protected irARegistrar(): void {
    void this.router.navigate(['/documentos/nuevo']);
  }

  private resolveErrorMessage(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) {
        return 'No se pudo conectar con el servidor.';
      }
      const apiMsg = (error.error as { message?: string } | null)?.message;
      if (apiMsg) {
        return apiMsg;
      }
    }
    return 'No se pudieron cargar los datos del dashboard.';
  }
}
