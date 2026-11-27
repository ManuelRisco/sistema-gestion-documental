import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { EtiquetaResumenResponse } from '../models';

@Injectable({ providedIn: 'root' })
export class EtiquetaService {
  private readonly http = inject(HttpClient);
  private readonly etiquetasApiUrl = `${environment.apiBaseUrl}/etiquetas`;

  listarActivas(): Observable<EtiquetaResumenResponse[]> {
    return this.http.get<EtiquetaResumenResponse[]>(this.etiquetasApiUrl);
  }
}
