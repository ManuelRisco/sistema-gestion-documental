import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CategoriaResponse, DepartamentoResponse } from '../models';

@Injectable({ providedIn: 'root' })
export class CatalogoService {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = environment.apiBaseUrl;

  listarCategorias(soloActivas = true): Observable<CategoriaResponse[]> {
    const params = new HttpParams().set('soloActivas', String(soloActivas));
    return this.http.get<CategoriaResponse[]>(`${this.apiBaseUrl}/categorias`, { params });
  }

  listarDepartamentos(soloActivos = true): Observable<DepartamentoResponse[]> {
    const params = new HttpParams().set('soloActivos', String(soloActivos));
    return this.http.get<DepartamentoResponse[]>(`${this.apiBaseUrl}/departamentos`, { params });
  }
}
