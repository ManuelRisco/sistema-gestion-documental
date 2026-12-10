# Sistema de Gestión Documental

Aplicación web corporativa para el registro, clasificación, control de acceso, versionado, reconocimiento óptico de texto (OCR), búsqueda y auditoría de documentos internos

## Stack tecnológico

- **Backend:** Java 25, Spring Boot `4.2.0`, Spring Security, Spring Data JPA (Hibernate `ddl-auto=validate`), SpringDoc OpenAPI `3.1.1`.
- **Frontend:** Angular `21.2` (standalone + signals), Angular Material `21.2`, Chart.js `4.6`, Vitest `4.0`.
- **Base de datos:** MariaDB `10.4+` (XAMPP), motor InnoDB (`utf8mb4_unicode_ci`), índices `FULLTEXT` y triggers de inmutabilidad en auditoría y versiones.
- **Extracción y OCR:** Apache PDFBox `3.0.8`, Tess4J `5.21.0` + Tesseract (`spa`), Apache Tika `3.3.1` (documentos Microsoft Office).

## Módulos principales

- **Autenticación y seguridad:** sesiones HTTP con cookie `JSESSIONID` (`HttpOnly`, `SameSite=Lax`), protección CSRF (`XSRF-TOKEN`), límite de intentos de inicio de sesión, cambio obligatorio/voluntario de contraseña y perfil de usuario.
- **Gestión documental:** registro con análisis preliminar y autorellenado de metadatos, detección de duplicados mediante `SHA-256`, almacenamiento físico externo, visor documental, historial inmutable de versiones y archivado.
- **Control de acceso documental:** matriz por rol (`ADMIN_TI`, `RESPONSABLE_AREA`, `EMPLEADO`), departamento y nivel de confidencialidad (`PUBLICO_INTERNO`, `DEPARTAMENTAL`, `CONFIDENCIAL`, `RESTRINGIDO`), con permisos granulares por usuario o departamento configurables desde el registro y desde el detalle del documento, edición en línea, fecha de expiración y protección del acceso del creador.
- **Motor OCR y análisis preliminar:** extracción de texto nativo en PDF, OCR en español sobre escaneos/imágenes y extracción en Office, con procesamiento asíncrono, persistencia de análisis preliminares en MariaDB, corrección manual preservando el texto original y reprocesamiento por versión.
- **Búsqueda avanzada:** filtros por metadatos y búsqueda `FULLTEXT` sobre texto OCR extraído y corregido.
- **Administración y auditoría:** gestión de usuarios, roles, departamentos y categorías documentales; módulo de auditoría inmutable exclusivo para `ADMIN_TI` con filtros por usuario, acción y rango de fechas.

## Estructura del repositorio

```text
.
├── backend/       # API REST Spring Boot 4.2.0 (Java 25 + Maven)
├── frontend/      # Aplicación SPA Angular 21 + Material + Vitest
├── database/      # Esquema SQL, datos semilla y migraciones idempotentes
├── docs/          # Guías técnicas de OCR y seguridad Angular/Spring
└── .env.example   # Plantilla de variables de entorno
```

## Requisitos previos

- JDK `25` y Maven `3.9+` (o el wrapper incluido `backend/mvnw.cmd`).
- Node.js `20+` y `npm`.
- MariaDB `10.4+` (XAMPP).
- Archivo de modelo `spa.traineddata` para Tesseract OCR (ver [docs/configuracion-ocr-tesseract.md](docs/configuracion-ocr-tesseract.md)).

## Puesta en marcha local

### 1. Base de datos (MariaDB)

Ejecutar los scripts en orden desde MariaDB / phpMyAdmin:

1. `database/01_schema.sql`
2. `database/02_seed.sql`

Para bases de datos creadas antes de las actualizaciones de OCR, aplicar también las migraciones idempotentes:

- `database/03_ocr_correccion_migration.sql`
- `database/03_ocr_analisis_preliminares.sql`

### 2. Variables de entorno

Copiar `.env.example` como `.env` en la raíz del proyecto y configurar credenciales, puerto (`SERVER_PORT`), orígenes permitidos (`CORS_ALLOWED_ORIGINS`), rutas de almacenamiento (`DOCUMENT_STORAGE_PATH`) y ruta de `tessdata` (`OCR_TESSDATA_PATH`).

> Si el backend corre en un host o puerto distinto a `8080`, actualizar `target` en `frontend/proxy.conf.json`.

### 3. Backend

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

- Documentación OpenAPI / Swagger UI: `/swagger-ui.html`
- Estado del servicio: `/actuator/health`

### 4. Frontend

```powershell
cd frontend
npm install
npm start
```

Disponible en `http://localhost:4200/` (con proxy `/api` configurado en `frontend/proxy.conf.json`).

## Pruebas y compilación

### Backend

```powershell
cd backend
mvn clean test
```

### Frontend

```powershell
cd frontend
npm run build
npm test -- --watch=false
```

## Documentación adicional

- [Configuración OCR: Tesseract + Tess4J (`spa`)](docs/configuracion-ocr-tesseract.md)
- [Integración de seguridad Angular 21 + Spring Security](docs/integracion-seguridad-angular21.md)
