import {
  EstadoAntivirus,
  EstadoDocumento,
  NivelConfidencialidad,
  OrigenRegistro,
} from './enums.model';

export interface EtiquetaResumenResponse {
  id: number;
  nombre: string;
  colorHex: string | null;
}

export interface DocumentoResponse {
  id: number;
  codigo: string;
  nombre: string;
  descripcion: string | null;
  categoriaId: number;
  categoriaCodigo: string;
  categoriaNombre: string;
  departamentoId: number;
  departamentoCodigo: string;
  departamentoNombre: string;
  fechaDocumento: string;
  numeroDocumento: string | null;
  proveedor: string | null;
  rucEmisor: string | null;
  nivelConfidencialidad: NivelConfidencialidad;
  estado: EstadoDocumento;
  origenRegistro: OrigenRegistro;
  conservarOriginalFisico: boolean;
  ubicacionFisica: string | null;
  metadatosExtra: string | null;
  versionActual: number;
  registradoPorId: number;
  registradoPorUsername: string;
  registradoPorNombreCompleto: string;
  modificadoPorId: number | null;
  modificadoPorUsername: string | null;
  etiquetas: EtiquetaResumenResponse[];
  creadoEn: string;
  actualizadoEn: string;
}

export interface DocumentoCreateRequest {
  nombre: string;
  descripcion?: string | null;
  categoriaId: number;
  departamentoId: number;
  fechaDocumento: string;
  numeroDocumento?: string | null;
  proveedor?: string | null;
  rucEmisor?: string | null;
  nivelConfidencialidad?: NivelConfidencialidad | null;
  origenRegistro?: OrigenRegistro | null;
  conservarOriginalFisico?: boolean | null;
  ubicacionFisica?: string | null;
  metadatosExtra?: string | null;
  etiquetaIds?: number[] | null;
  permisosIniciales?: DocumentoPermisoRequest[] | null;
}

export interface DocumentoUpdateRequest {
  nombre: string;
  descripcion?: string | null;
  categoriaId: number;
  fechaDocumento: string;
  numeroDocumento?: string | null;
  proveedor?: string | null;
  rucEmisor?: string | null;
  nivelConfidencialidad: NivelConfidencialidad;
  conservarOriginalFisico?: boolean | null;
  ubicacionFisica?: string | null;
  metadatosExtra?: string | null;
  etiquetaIds?: number[] | null;
}

export interface DocumentoFiltroRequest {
  nombre?: string | null;
  codigo?: string | null;
  departamentoId?: number | null;
  categoriaId?: number | null;
  fechaDesde?: string | null;
  fechaHasta?: string | null;
  numeroDocumento?: string | null;
  rucEmisor?: string | null;
  proveedor?: string | null;
  registradoPorId?: number | null;
  estado?: EstadoDocumento | null;
  nivelConfidencialidad?: NivelConfidencialidad | null;
}

export interface DocumentoVersionResponse {
  id: number;
  numeroVersion: number;
  nombreOriginal: string;
  tipoMime: string;
  extension: string;
  tamanoBytes: number;
  sha256: string;
  comentarioVersion: string | null;
  esActual: boolean;
  estadoAntivirus: EstadoAntivirus;
  subidoPorUsername: string;
  creadoEn: string;
}

export interface DocumentoPermisoRequest {
  usuarioId?: number | null;
  departamentoId?: number | null;
  puedeVer?: boolean | null;
  puedeDescargar?: boolean | null;
  puedeEditar?: boolean | null;
  motivo?: string | null;
  expiraEn?: string | null;
}

export interface DocumentoPermisoResponse {
  id: number;
  documentoId: number;
  usuarioId: number | null;
  username: string | null;
  departamentoId: number | null;
  departamentoNombre: string | null;
  puedeVer: boolean;
  puedeDescargar: boolean;
  puedeEditar: boolean;
  motivo: string | null;
  otorgadoPorUsername: string;
  expiraEn: string | null;
  activo: boolean;
  creadoEn: string;
}

export interface UsuarioDestinatarioResponse {
  id: number;
  username: string;
  nombreCompleto: string;
  departamentoNombre: string;
}
