import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { SKIP_ERROR_TOAST } from '../interceptors/http-context.tokens';
import {
  BusquedaContenidoFiltroRequest,
  DocumentoBusquedaContenidoResponse,
  OcrCorreccionRequest,
  OcrResultadoResponse,
  OcrStatusResponse,
  PageQueryParams,
  PageResponse,
} from '../models';

export interface OcrRequestOptions {
  skipErrorToast?: boolean;
}

@Injectable({ providedIn: 'root' })
export class OcrService {
  private readonly http = inject(HttpClient);
  private readonly ocrApiUrl = `${environment.apiBaseUrl}/ocr`;
  private readonly documentosApiUrl = `${environment.apiBaseUrl}/documentos`;

  obtenerEstado(): Observable<OcrStatusResponse> {
    return this.http.get<OcrStatusResponse>(`${this.ocrApiUrl}/estado`);
  }

  obtenerOcrActual(
    documentoId: number,
    options: OcrRequestOptions = {},
  ): Observable<OcrResultadoResponse> {
    return this.http.get<OcrResultadoResponse>(`${this.documentosApiUrl}/${documentoId}/ocr`, {
      context: this.buildContext(options),
    });
  }

  obtenerOcrPorVersion(
    documentoId: number,
    versionId: number,
    options: OcrRequestOptions = {},
  ): Observable<OcrResultadoResponse> {
    return this.http.get<OcrResultadoResponse>(
      `${this.documentosApiUrl}/${documentoId}/versiones/${versionId}/ocr`,
      {
        context: this.buildContext(options),
      },
    );
  }

  reprocesarVersion(documentoId: number, versionId: number): Observable<OcrResultadoResponse> {
    return this.http.post<OcrResultadoResponse>(
      `${this.documentosApiUrl}/${documentoId}/versiones/${versionId}/ocr/reprocesar`,
      {},
    );
  }

  guardarCorreccion(
    documentoId: number,
    versionId: number,
    payload: OcrCorreccionRequest,
  ): Observable<OcrResultadoResponse> {
    return this.http.put<OcrResultadoResponse>(
      `${this.documentosApiUrl}/${documentoId}/versiones/${versionId}/ocr/correccion`,
      payload,
    );
  }

  buscarContenido(
    filtro: BusquedaContenidoFiltroRequest,
    query: PageQueryParams = {},
  ): Observable<PageResponse<DocumentoBusquedaContenidoResponse>> {
    let params = new HttpParams().set('q', filtro.q.trim());

    if (query.page !== undefined) {
      params = params.set('page', String(query.page));
    }
    if (query.size !== undefined) {
      params = params.set('size', String(query.size));
    }

    params = this.appendIfPresent(params, 'departamentoId', filtro.departamentoId);
    params = this.appendIfPresent(params, 'categoriaId', filtro.categoriaId);
    params = this.appendIfPresent(params, 'fechaDesde', filtro.fechaDesde);
    params = this.appendIfPresent(params, 'fechaHasta', filtro.fechaHasta);
    params = this.appendIfPresent(params, 'numeroDocumento', filtro.numeroDocumento);
    params = this.appendIfPresent(params, 'rucEmisor', filtro.rucEmisor);
    params = this.appendIfPresent(params, 'proveedor', filtro.proveedor);

    return this.http.get<PageResponse<DocumentoBusquedaContenidoResponse>>(
      `${this.documentosApiUrl}/buscar-contenido`,
      { params },
    );
  }

  private buildContext(options: OcrRequestOptions): HttpContext | undefined {
    return options.skipErrorToast ? new HttpContext().set(SKIP_ERROR_TOAST, true) : undefined;
  }

  private appendIfPresent(
    params: HttpParams,
    key: string,
    value: string | number | null | undefined,
  ): HttpParams {
    if (value === null || value === undefined) {
      return params;
    }
    const text = String(value).trim();
    if (!text) {
      return params;
    }
    return params.set(key, text);
  }
}
