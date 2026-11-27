import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuditoriaFiltroParams, AuditoriaResponse, PageResponse } from '../models';

@Injectable({ providedIn: 'root' })
export class AuditoriaService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiBaseUrl}/auditoria`;

  listar(params: AuditoriaFiltroParams = {}): Observable<PageResponse<AuditoriaResponse>> {
    let httpParams = new HttpParams();

    if (params.usuarioId !== null && params.usuarioId !== undefined) {
      httpParams = httpParams.set('usuarioId', String(params.usuarioId));
    }
    if (params.accion && params.accion.trim()) {
      httpParams = httpParams.set('accion', params.accion.trim());
    }
    if (params.fechaDesde && params.fechaDesde.trim()) {
      httpParams = httpParams.set('fechaDesde', params.fechaDesde.trim());
    }
    if (params.fechaHasta && params.fechaHasta.trim()) {
      httpParams = httpParams.set('fechaHasta', params.fechaHasta.trim());
    }
    if (params.page !== undefined) {
      httpParams = httpParams.set('page', String(params.page));
    }
    if (params.size !== undefined) {
      httpParams = httpParams.set('size', String(params.size));
    }
    if (params.sort && params.sort.trim()) {
      httpParams = httpParams.set('sort', params.sort.trim());
    }

    return this.http.get<PageResponse<AuditoriaResponse>>(this.baseUrl, {
      params: httpParams,
    });
  }
}
