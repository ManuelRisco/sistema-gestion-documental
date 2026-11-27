import { RolCodigo } from './enums.model';

export interface LoginRequest {
  username: string;
  password: string;
}

export interface AuthUserResponse {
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
  requiereCambioPassword: boolean;
  ultimoAcceso: string | null;
}

export interface CsrfTokenResponse {
  headerName: string;
  parameterName: string;
  token: string;
}

export interface CambiarPasswordRequest {
  passwordActual: string;
  passwordNueva: string;
}
