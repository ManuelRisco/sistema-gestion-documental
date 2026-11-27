import { RolCodigo } from './enums.model';

export interface DepartamentoRequest {
  codigo: string;
  nombre: string;
  descripcion?: string | null;
}

export interface DepartamentoResponse {
  id: number;
  codigo: string;
  nombre: string;
  descripcion: string | null;
  activo: boolean;
  creadoEn: string;
  actualizadoEn: string;
}

export interface EstadoActivoRequest {
  activo: boolean;
}

export interface CategoriaRequest {
  codigo: string;
  nombre: string;
  descripcion?: string | null;
  requiereOcrPorDefecto?: boolean | null;
}

export interface CategoriaResponse {
  id: number;
  codigo: string;
  nombre: string;
  descripcion: string | null;
  requiereOcrPorDefecto: boolean;
  activo: boolean;
  creadoEn: string;
  actualizadoEn: string;
}

export interface UsuarioCreateRequest {
  username: string;
  email: string;
  password: string;
  nombres: string;
  apellidos: string;
  departamentoId: number;
  roles: RolCodigo[];
  puedeSubirDocumentos?: boolean | null;
}

export interface UsuarioUpdateRequest {
  email: string;
  nombres: string;
  apellidos: string;
  departamentoId: number;
  roles: RolCodigo[];
  puedeSubirDocumentos?: boolean | null;
}

export interface UsuarioResponse {
  id: number;
  username: string;
  email: string;
  nombres: string;
  apellidos: string;
  departamentoId: number;
  departamentoCodigo: string;
  departamentoNombre: string;
  roles: RolCodigo[];
  puedeSubirDocumentos: boolean;
  activo: boolean;
  requiereCambioPassword: boolean;
  ultimoAcceso: string | null;
  creadoEn: string;
  actualizadoEn: string;
}

export interface AuditoriaResponse {
  id: number;
  usuarioId: number | null;
  username: string | null;
  usernameIntento: string | null;
  documentoId: number | null;
  documentoCodigo: string | null;
  accion: string;
  entidadAfectada: string;
  entidadId: number | null;
  ipOrigen: string | null;
  userAgent: string | null;
  detalles: string | null;
  fechaEvento: string;
}

export interface AuditoriaFiltroParams {
  usuarioId?: number | null;
  accion?: string | null;
  fechaDesde?: string | null;
  fechaHasta?: string | null;
  page?: number;
  size?: number;
  sort?: string;
}
