import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { DashboardResumenResponse } from '../models';

@Injectable({ providedIn: 'root' })
export class DashboardService {
  private readonly http = inject(HttpClient);
  private readonly dashboardApiUrl = `${environment.apiBaseUrl}/dashboard`;

  obtenerResumen(): Observable<DashboardResumenResponse> {
    return this.http.get<DashboardResumenResponse>(`${this.dashboardApiUrl}/resumen`);
  }
}
