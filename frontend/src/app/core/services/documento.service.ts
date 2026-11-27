import {
  HttpClient,
  HttpContext,
  HttpEvent,
  HttpParams,
  HttpResponse,
} from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { SKIP_ERROR_TOAST } from '../interceptors/http-context.tokens';
import {
  DocumentoCreateRequest,
  DocumentoFiltroRequest,
  DocumentoMetadataSugeridaResponse,
  DocumentoPermisoRequest,
  DocumentoPermisoResponse,
  DocumentoResponse,
  DocumentoUpdateRequest,
  DocumentoVersionResponse,
  PageQueryParams,
  PageResponse,
  UsuarioDestinatarioResponse,
} from '../models';

export interface RegistrarArchivoOptions {
  confirmarDuplicado?: boolean;
  comentarioVersion?: string;
  analysisId?: string | null;
}

@Injectable({ providedIn: 'root' })
export class DocumentoService {
  private readonly http = inject(HttpClient);
  private readonly documentosApiUrl = `${environment.apiBaseUrl}/documentos`;

  listar(query: PageQueryParams = {}): Observable<PageResponse<DocumentoResponse>> {
    const params = this.buildPageParams(query);
    return this.http.get<PageResponse<DocumentoResponse>>(this.documentosApiUrl, { params });
  }

  buscar(
    filtro: DocumentoFiltroRequest,
    query: PageQueryParams = {},
  ): Observable<PageResponse<DocumentoResponse>> {
    let params = this.buildPageParams(query);
    params = this.appendIfPresent(params, 'nombre', filtro.nombre);
    params = this.appendIfPresent(params, 'codigo', filtro.codigo);
    params = this.appendIfPresent(params, 'departamentoId', filtro.departamentoId);
    params = this.appendIfPresent(params, 'categoriaId', filtro.categoriaId);
    params = this.appendIfPresent(params, 'fechaDesde', filtro.fechaDesde);
    params = this.appendIfPresent(params, 'fechaHasta', filtro.fechaHasta);
    params = this.appendIfPresent(params, 'numeroDocumento', filtro.numeroDocumento);
    params = this.appendIfPresent(params, 'rucEmisor', filtro.rucEmisor);
    params = this.appendIfPresent(params, 'proveedor', filtro.proveedor);
    params = this.appendIfPresent(params, 'registradoPorId', filtro.registradoPorId);
    params = this.appendIfPresent(params, 'estado', filtro.estado);
    params = this.appendIfPresent(params, 'nivelConfidencialidad', filtro.nivelConfidencialidad);

    return this.http.get<PageResponse<DocumentoResponse>>(`${this.documentosApiUrl}/buscar`, {
      params,
    });
  }

  obtenerPorId(id: number): Observable<DocumentoResponse> {
    return this.http.get<DocumentoResponse>(`${this.documentosApiUrl}/${id}`);
  }

  actualizar(id: number, payload: DocumentoUpdateRequest): Observable<DocumentoResponse> {
    return this.http.put<DocumentoResponse>(`${this.documentosApiUrl}/${id}`, payload);
  }

  archivar(id: number): Observable<DocumentoResponse> {
    return this.http.patch<DocumentoResponse>(`${this.documentosApiUrl}/${id}/archivar`, {});
  }

  desarchivar(id: number): Observable<DocumentoResponse> {
    return this.http.patch<DocumentoResponse>(`${this.documentosApiUrl}/${id}/desarchivar`, {});
  }

  registrarConArchivo(
    metadata: DocumentoCreateRequest,
    archivo: File,
    options: RegistrarArchivoOptions = {},
  ): Observable<HttpEvent<DocumentoResponse>> {
    const formData = new FormData();
    formData.append(
      'metadata',
      new Blob([JSON.stringify(metadata)], { type: 'application/json' }),
    );
    formData.append('archivo', archivo, archivo.name);

    let params = new HttpParams().set(
      'confirmarDuplicado',
      options.confirmarDuplicado ? 'true' : 'false',
    );
    if (options.comentarioVersion?.trim()) {
      params = params.set('comentarioVersion', options.comentarioVersion.trim());
    }
    if (options.analysisId?.trim()) {
      params = params.set('analysisId', options.analysisId.trim());
    }

    return this.http.post<DocumentoResponse>(this.documentosApiUrl, formData, {
      params,
      reportProgress: true,
      observe: 'events',
      context: new HttpContext().set(SKIP_ERROR_TOAST, true),
    });
  }

  analizarArchivo(archivo: File): Observable<DocumentoMetadataSugeridaResponse> {
    const formData = new FormData();
    formData.append('archivo', archivo, archivo.name);
    return this.http.post<DocumentoMetadataSugeridaResponse>(
      `${this.documentosApiUrl}/analizar`,
      formData,
      {
        context: new HttpContext().set(SKIP_ERROR_TOAST, true),
      },
    );
  }

  listarVersiones(documentoId: number): Observable<DocumentoVersionResponse[]> {
    return this.http.get<DocumentoVersionResponse[]>(
      `${this.documentosApiUrl}/${documentoId}/versiones`,
    );
  }

  subirNuevaVersion(
    documentoId: number,
    archivo: File,
    options: RegistrarArchivoOptions = {},
  ): Observable<HttpEvent<DocumentoVersionResponse>> {
    const formData = new FormData();
    formData.append('archivo', archivo, archivo.name);

    let params = new HttpParams().set(
      'confirmarDuplicado',
      options.confirmarDuplicado ? 'true' : 'false',
    );
    if (options.comentarioVersion?.trim()) {
      params = params.set('comentarioVersion', options.comentarioVersion.trim());
    }

    return this.http.post<DocumentoVersionResponse>(
      `${this.documentosApiUrl}/${documentoId}/versiones`,
      formData,
      {
        params,
        reportProgress: true,
        observe: 'events',
        context: new HttpContext().set(SKIP_ERROR_TOAST, true),
      },
    );
  }

  obtenerArchivo(
    documentoId: number,
    options: { versionId?: number; preview?: boolean } = {},
  ): Observable<HttpResponse<Blob>> {
    const params = new HttpParams().set('preview', options.preview ? 'true' : 'false');
    const url = options.versionId
      ? `${this.documentosApiUrl}/${documentoId}/versiones/${options.versionId}/archivo`
      : `${this.documentosApiUrl}/${documentoId}/archivo`;

    return this.http.get(url, {
      params,
      responseType: 'blob',
      observe: 'response',
      context: options.preview ? new HttpContext().set(SKIP_ERROR_TOAST, true) : undefined,
    });
  }

  listarPermisos(documentoId: number): Observable<DocumentoPermisoResponse[]> {
    return this.http.get<DocumentoPermisoResponse[]>(
      `${this.documentosApiUrl}/${documentoId}/permisos`,
    );
  }

  listarDestinatariosUsuarios(documentoId: number): Observable<UsuarioDestinatarioResponse[]> {
    return this.http.get<UsuarioDestinatarioResponse[]>(
      `${this.documentosApiUrl}/${documentoId}/permisos/destinatarios-usuarios`,
    );
  }

  listarDestinatariosUsuariosRegistro(): Observable<UsuarioDestinatarioResponse[]> {
    return this.http.get<UsuarioDestinatarioResponse[]>(
      `${this.documentosApiUrl}/permisos/destinatarios-usuarios`,
    );
  }

  otorgarPermiso(
    documentoId: number,
    payload: DocumentoPermisoRequest,
  ): Observable<DocumentoPermisoResponse> {
    return this.http.post<DocumentoPermisoResponse>(
      `${this.documentosApiUrl}/${documentoId}/permisos`,
      payload,
    );
  }

  actualizarPermiso(
    documentoId: number,
    permisoId: number,
    payload: DocumentoPermisoRequest,
  ): Observable<DocumentoPermisoResponse> {
    return this.http.put<DocumentoPermisoResponse>(
      `${this.documentosApiUrl}/${documentoId}/permisos/${permisoId}`,
      payload,
    );
  }

  revocarPermiso(documentoId: number, permisoId: number): Observable<void> {
    return this.http.delete<void>(
      `${this.documentosApiUrl}/${documentoId}/permisos/${permisoId}`,
    );
  }

  private buildPageParams(query: PageQueryParams): HttpParams {
    let params = new HttpParams();
    if (query.page !== undefined) {
      params = params.set('page', String(query.page));
    }
    if (query.size !== undefined) {
      params = params.set('size', String(query.size));
    }
    if (query.sort) {
      params = params.set('sort', query.sort);
    }
    return params;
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
