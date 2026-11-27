import {
  EstadoDocumento,
  EstadoOcr,
  MetodoExtraccionOcr,
  NivelConfidencialidad,
} from './enums.model';

export interface OcrResultadoResponse {
  id: number;
  documentoId: number;
  versionId: number;
  estado: EstadoOcr;
  metodoExtraccion: MetodoExtraccionOcr;
  textoExtraido: string | null;
  textoCorregido: string | null;
  textoEfectivo: string | null;
  idioma: string | null;
  paginasProcesadas: number | null;
  confianzaPromedio: number | null;
  mensajeError: string | null;
  intentos: number;
  revisadoManualmente: boolean;
  revisadoPorUsername: string | null;
  revisadoEn: string | null;
  iniciadoEn: string | null;
  completadoEn: string | null;
}

export interface DocumentoMetadataSugeridaResponse {
  analysisId: string | null;
  sha256: string;
  metodoExtraccion: MetodoExtraccionOcr;
  confianzaOcrPromedio: number | null;
  tipoDocumentoDetectado: string | null;
  categoriaSugeridaCodigo: string | null;
  rucEmisor: string | null;
  rucEmisorValido: boolean | null;
  razonSocialEmisor: string | null;
  serie: string | null;
  correlativo: string | null;
  numeroDocumento: string | null;
  fechaEmision: string | null;
  moneda: string | null;
  baseImponible: number | null;
  igv: number | null;
  importeTotal: number | null;
  clienteTipoDocumento: string | null;
  clienteNumeroDocumento: string | null;
  clienteNombre: string | null;
  camposReconocidos: string[];
  camposNoReconocidos: string[];
  confianzaPorCampo: Record<string, number>;
  advertencias: string[];
}

export interface BusquedaContenidoFiltroRequest {
  q: string;
  departamentoId?: number | null;
  categoriaId?: number | null;
  fechaDesde?: string | null;
  fechaHasta?: string | null;
  numeroDocumento?: string | null;
  rucEmisor?: string | null;
  proveedor?: string | null;
}

export interface OcrCorreccionRequest {
  textoCorregido: string;
}

export interface OcrStatusResponse {
  enabled: boolean;
  tesseractDisponible: boolean;
  ejecutableCliDisponible: boolean;
  tessdataDisponible: boolean;
  idiomaConfigurado: string;
  idiomaDisponible: boolean;
  erroresConfiguracion: string[];
  pendientes: number;
  procesando: number;
  completados: number;
  errores: number;
}

export interface DocumentoBusquedaContenidoResponse {
  documentoId: number;
  codigo: string;
  nombre: string;
  departamentoId: number;
  departamentoNombre: string;
  categoriaId: number;
  categoriaNombre: string;
  fechaDocumento: string;
  numeroDocumento: string | null;
  rucEmisor: string | null;
  proveedor: string | null;
  nivelConfidencialidad: NivelConfidencialidad;
  estado: EstadoDocumento;
  versionId: number;
  numeroVersion: number;
  estadoOcr: EstadoOcr;
  relevancia: number | null;
  origenCoincidencia: string;
  fragmento: string | null;
}
