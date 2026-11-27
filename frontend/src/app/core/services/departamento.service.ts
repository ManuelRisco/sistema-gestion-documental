import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  DepartamentoRequest,
  DepartamentoResponse,
  EstadoActivoRequest,
} from '../models';

@Injectable({ providedIn: 'root' })
export class DepartamentoService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/departamentos`;

  listar(soloActivos = false): Observable<DepartamentoResponse[]> {
    const params = new HttpParams().set('soloActivos', String(soloActivos));
    return this.http.get<DepartamentoResponse[]>(this.apiUrl, { params });
  }

  obtenerPorId(id: number): Observable<DepartamentoResponse> {
    return this.http.get<DepartamentoResponse>(`${this.apiUrl}/${id}`);
  }

  crear(payload: DepartamentoRequest): Observable<DepartamentoResponse> {
    return this.http.post<DepartamentoResponse>(this.apiUrl, payload);
  }

  actualizar(id: number, payload: DepartamentoRequest): Observable<DepartamentoResponse> {
    return this.http.put<DepartamentoResponse>(`${this.apiUrl}/${id}`, payload);
  }

  cambiarEstado(id: number, activo: boolean): Observable<DepartamentoResponse> {
    const body: EstadoActivoRequest = { activo };
    return this.http.patch<DepartamentoResponse>(`${this.apiUrl}/${id}/estado`, body);
  }
}
