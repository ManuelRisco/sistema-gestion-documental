package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import com.tecnofilm.gestiondocumental.exception.StorageException;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Service;
import org.xml.sax.SAXException;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Extrae texto de documentos Microsoft Office (.doc, .docx, .xls, .xlsx)
 * utilizando Apache Tika 3.x y tika-parser-microsoft-module.
 */
@Service
public class OfficeExtractionService {

    private static final int MAX_EXTRACTED_CHARS = 2_000_000;

    public OcrExtractionResult extract(Path filePath) {
        AutoDetectParser parser = new AutoDetectParser();
        BodyContentHandler handler = new BodyContentHandler(MAX_EXTRACTED_CHARS);
        Metadata metadata = new Metadata();
        ParseContext context = new ParseContext();

        try (InputStream is = new BufferedInputStream(Files.newInputStream(filePath))) {
            parser.parse(is, handler, metadata, context);
            String raw = handler.toString();
            String cleaned = raw != null ? raw.replaceAll("\\s+", " ").trim() : "";
            return new OcrExtractionResult(
                    cleaned,
                    MetodoExtraccionOcr.TEXTO_NATIVO,
                    1,
                    null
            );
        } catch (IOException | SAXException | TikaException ex) {
            throw new StorageException("No se pudo extraer texto del documento Office: " + ex.getMessage(), ex);
        }
    }
}
