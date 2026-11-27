# Guía de Configuración OCR: Tesseract + Tess4J (`spa`)

## 1. Arquitectura OCR en el Backend

El módulo OCR combina tres motores complementarios:
- **Apache PDFBox `3.0.8`:** extrae texto nativo de PDFs digitales página por página; si una página no tiene suficiente texto seleccionable, la renderiza con `PDFRenderer` a 300 DPI.
- **Tess4J `5.21.0` + Tesseract:** ejecuta reconocimiento óptico sobre imágenes (`JPG`, `PNG`, `TIFF`) y páginas escaneadas de PDF usando el modelo preentrenado en español (`spa.traineddata`).
- **Apache Tika `3.3.1` + `tika-parser-microsoft-module`:** extrae texto de documentos Office (`.doc`, `.docx`, `.xls`, `.xlsx`).

> **Nota sobre binarios nativos en Windows:** `net.sourceforge.tess4j:tess4j:5.21.0` empaqueta internamente la librería nativa `win32-x86-64/libtesseract554.dll` (y JNA la carga automáticamente), pero solo incluye por defecto `eng.traineddata` y `osd.traineddata`. Por ello es indispensable contar con el archivo preentrenado **`spa.traineddata`** en la carpeta configurada en `OCR_TESSDATA_PATH`.

## 2. Instalación del ejecutable de Tesseract en Windows (Opcional / Recomendado)

Si deseas contar además con el CLI oficial `tesseract.exe` en `C:/Program Files/Tesseract-OCR/`:
1. Descarga el instalador oficial de UB Mannheim para Windows (`tesseract-ocr-w64-setup-5.4.x.exe`) o ejecuta desde PowerShell **como Administrador**:
   ```powershell
   winget install --id UB-Mannheim.TesseractOCR --exact
   ```
2. Durante la instalación, marca **Additional script/language data -> Spanish (`spa`)**.
3. Verifica la instalación:
   ```powershell
   "C:\Program Files\Tesseract-OCR\tesseract.exe" --version
   "C:\Program Files\Tesseract-OCR\tesseract.exe" --list-langs
   ```

## 3. Modelo preentrenado en español (`spa.traineddata`)

En este entorno local:
- El modelo preentrenado `spa.traineddata` (de `tesseract-ocr/tessdata_fast`) se ubicó en `C:/tecnofilm/tessdata/spa.traineddata` (sin requerir elevación UAC sobre `Program Files`), y se configuró `OCR_TESSDATA_PATH=C:/tecnofilm/tessdata` en `.env`.
- Si instalas Tesseract en `C:/Program Files/Tesseract-OCR/`, puedes copiar `spa.traineddata` dentro de `C:/Program Files/Tesseract-OCR/tessdata/` y actualizar `OCR_TESSDATA_PATH` en `.env`.

## 4. Verificación desde la API

El endpoint `GET /api/ocr/estado` (roles `ADMIN_TI` y `RESPONSABLE_AREA`) informa en tiempo real:
- Si `OCR_ENABLED` está activo.
- Si `OCR_TESSDATA_PATH` existe.
- Si `{OCR_LANGUAGE}.traineddata` (`spa.traineddata`) está disponible.
- Conteos actuales en MariaDB (`PENDIENTE`, `PROCESANDO`, `COMPLETADO`, `ERROR`).
