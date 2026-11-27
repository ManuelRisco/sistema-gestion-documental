import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  CategoriaRequest,
  CategoriaResponse,
  EstadoActivoRequest,
} from '../models';

@Injectable({ providedIn: 'root' })
export class CategoriaService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/categorias`;

  listar(soloActivas = false): Observable<CategoriaResponse[]> {
    const params = new HttpParams().set('soloActivas', String(soloActivas));
    return this.http.get<CategoriaResponse[]>(this.apiUrl, { params });
  }

  obtenerPorId(id: number): Observable<CategoriaResponse> {
    return this.http.get<CategoriaResponse>(`${this.apiUrl}/${id}`);
  }

  crear(payload: CategoriaRequest): Observable<CategoriaResponse> {
    return this.http.post<CategoriaResponse>(this.apiUrl, payload);
  }

  actualizar(id: number, payload: CategoriaRequest): Observable<CategoriaResponse> {
    return this.http.put<CategoriaResponse>(`${this.apiUrl}/${id}`, payload);
  }

  cambiarEstado(id: number, activo: boolean): Observable<CategoriaResponse> {
    const body: EstadoActivoRequest = { activo };
    return this.http.patch<CategoriaResponse>(`${this.apiUrl}/${id}/estado`, body);
  }
}
