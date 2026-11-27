export interface ApiError {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors: Record<string, string> | null;
}

export interface DuplicateFileWarningResponse {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  duplicadoDetectado: boolean;
  sha256: string;
  cantidadCoincidencias: number;
  documentosCoincidentesVisibles: string[];
}
