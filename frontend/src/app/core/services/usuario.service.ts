import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  EstadoActivoRequest,
  PageQueryParams,
  PageResponse,
  UsuarioCreateRequest,
  UsuarioResponse,
  UsuarioUpdateRequest,
} from '../models';

export interface UsuarioQueryParams extends PageQueryParams {
  departamentoId?: number | null;
}

@Injectable({ providedIn: 'root' })
export class UsuarioService {
  private readonly http = inject(HttpClient);
  private readonly usuariosApiUrl = `${environment.apiBaseUrl}/usuarios`;

  listar(query: UsuarioQueryParams = {}): Observable<PageResponse<UsuarioResponse>> {
    let params = new HttpParams();
    if (query.departamentoId !== null && query.departamentoId !== undefined) {
      params = params.set('departamentoId', String(query.departamentoId));
    }
    if (query.page !== undefined) {
      params = params.set('page', String(query.page));
    }
    if (query.size !== undefined) {
      params = params.set('size', String(query.size));
    }
    if (query.sort) {
      params = params.set('sort', query.sort);
    }

    return this.http.get<PageResponse<UsuarioResponse>>(this.usuariosApiUrl, { params });
  }

  obtenerPorId(id: number): Observable<UsuarioResponse> {
    return this.http.get<UsuarioResponse>(`${this.usuariosApiUrl}/${id}`);
  }

  crear(payload: UsuarioCreateRequest): Observable<UsuarioResponse> {
    return this.http.post<UsuarioResponse>(this.usuariosApiUrl, payload);
  }

  actualizar(id: number, payload: UsuarioUpdateRequest): Observable<UsuarioResponse> {
    return this.http.put<UsuarioResponse>(`${this.usuariosApiUrl}/${id}`, payload);
  }

  cambiarEstado(id: number, activo: boolean): Observable<UsuarioResponse> {
    const body: EstadoActivoRequest = { activo };
    return this.http.patch<UsuarioResponse>(`${this.usuariosApiUrl}/${id}/estado`, body);
  }
}
