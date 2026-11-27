export const environment = {
  production: false,
  apiBaseUrl: '/api',
  appName: 'Sistema de Gestión Documental',
  companyName: 'Tecnofilm S.A.C.',
  maxUploadSizeMb: 25,
  allowedExtensions: ['pdf', 'doc', 'docx', 'xls', 'xlsx', 'jpg', 'jpeg', 'png', 'tif', 'tiff'] as const,
};
