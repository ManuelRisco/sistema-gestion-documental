import { EstadoDocumento, NivelConfidencialidad } from './enums.model';

export interface DashboardAgrupacionItem {
  id: number;
  codigo: string;
  nombre: string;
  total: number;
}

export interface DashboardOcrResumen {
  pendientes: number;
  procesando: number;
  completados: number;
  errores: number;
}

export interface DashboardOcrTecnico {
  enabled: boolean;
  tesseractDisponible: boolean;
  idiomaDisponible: boolean;
  idiomaConfigurado: string;
  erroresConfiguracion: string[];
}

export interface DashboardDocumentoReciente {
  id: number;
  codigo: string;
  nombre: string;
  departamentoNombre: string;
  fechaDocumento: string;
  estado: EstadoDocumento;
  nivelConfidencialidad: NivelConfidencialidad;
}

export interface DashboardResumenResponse {
  totalDocumentos: number;
  almacenamientoBytes: number;
  porDepartamento: DashboardAgrupacionItem[];
  porCategoria: DashboardAgrupacionItem[];
  ocr: DashboardOcrResumen;
  ocrTecnico: DashboardOcrTecnico | null;
  documentosRecientes: DashboardDocumentoReciente[];
}
