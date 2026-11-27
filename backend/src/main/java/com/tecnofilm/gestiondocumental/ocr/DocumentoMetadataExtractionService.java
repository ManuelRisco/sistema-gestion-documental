package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.dto.ocr.DocumentoMetadataSugeridaResponse;
import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio determinista local para extraer metadatos estructurados de comprobantes de pago peruanos
 * (facturas, boletas, notas y recibos) a partir de texto nativo o reconocido por OCR,
 * sin invocar servicios ni IA externos.
 */
@Service
public class DocumentoMetadataExtractionService {

    private static final int[] RUC_PESOS = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
    private static final Set<String> RUC_PREFIJOS_VALIDOS = Set.of("10", "15", "16", "17", "20");

    private static final Pattern LABELED_RUC_PATTERN = Pattern.compile(
            "(?iu)R\\.?\\s*U\\.?\\s*C\\.?\\s*(?:N[°º.]*)?\\s*[:\\-]?\\s*([0-9]{11})\\b"
    );
    private static final Pattern UNLABELED_RUC_PATTERN = Pattern.compile("\\b((?:10|15|16|17|20)[0-9]{9})\\b");
    private static final Pattern DNI_PATTERN = Pattern.compile(
            "(?iu)D\\.?\\s*N\\.?\\s*I\\.?\\s*(?:N[°º.]*)?\\s*[:\\-]?\\s*([0-9]{8})\\b"
    );

    private static final Pattern ELECTRONIC_SERIES_PATTERN = Pattern.compile(
            "(?iu)\\b((?:[FB][A-Z0-9][0-9O]{2})|(?:[ET][0-9O]{3}))\\s*[-–—]\\s*([0-9O]{1,8})\\b"
    );
    private static final Pattern LABELED_NUMERIC_SERIES_PATTERN = Pattern.compile(
            "(?iu)(?:SERIE\\s*(?:Y\\s*N[ÚU]MERO)?|N[°º.]?|COMPROBANTE)\\s*[:\\-]?\\s*([0-9]{3,4})\\s*[-–—]\\s*([0-9]{1,8})\\b"
    );

    private static final Pattern CLIENT_BOUNDARY_PATTERN = Pattern.compile(
            "(?iu)^.*\\b(?:SE[ÑN]OR(?:\\(ES\\)|ES)?|CLIENTE|ADQUIRENTE|RAZ[ÓO]N\\s+SOCIAL\\s+(?:DEL\\s+)?CLIENTE)\\b.*"
    );
    private static final Pattern CLIENT_NAME_PATTERN = Pattern.compile(
            "(?iu)(?:SE[ÑN]OR(?:\\(ES\\)|ES)?|ADQUIRENTE|RAZ[ÓO]N\\s+SOCIAL\\s+(?:DEL\\s+)?CLIENTE|CLIENTE)\\s*[:\\-;]\\s*(.+)$"
    );
    private static final Pattern LABELED_RAZON_SOCIAL_PATTERN = Pattern.compile(
            "(?iu)^[|\\[\\]\\s]*(?:RAZ[ÓO]N\\s+SOCIAL|DENOMINACI[ÓO]N(?:\\s+SOCIAL)?)(?:\\s+(?:DEL\\s+)?(?:EMISOR|CLIENTE))?\\s*[^\\w\\n]{0,4}[:\\-;]\\s*(.+)$"
    );
    private static final Pattern LABELED_RAZON_SOCIAL_HEADER_PATTERN = Pattern.compile(
            "(?iu)^[|\\[\\]\\s]*(?:RAZ[ÓO]N\\s+SOCIAL|DENOMINACI[ÓO]N(?:\\s+SOCIAL)?)(?:\\s+(?:DEL\\s+)?(?:EMISOR|CLIENTE))?\\s*[:\\-;]?\\s*$"
    );
    private static final Pattern CLIENT_LABELED_RUC_PATTERN = Pattern.compile(
            "(?iu)(?:R\\.?\\s*U\\.?\\s*C\\.?|N[ÚU]MERO\\s+DE\\s+DOCUMENTO)\\s*[^\\w\\n]{0,3}[:\\-]?\\s*([0-9]{11})\\b"
    );
    private static final Pattern LEGAL_SUFFIX_INLINE = Pattern.compile(
            "(?iu).*\\b(?:S\\.A\\.C\\.|S\\.A\\.A\\.|S\\.R\\.L\\.|E\\.I\\.R\\.L\\.|S\\.C\\.R\\.L\\.|S\\.?A\\.?C\\.?|S\\.?R\\.?L\\.?|E\\.?I\\.?R\\.?L\\.?|SAC|SAA|SRL|EIRL|S\\.A\\.)\\b.*"
    );
    private static final Pattern IGNORE_ISSUER_LINE_PATTERN = Pattern.compile(
            "(?iu)^(?:AV\\.?|JR\\.?|CALLE|URB\\.?|MZ\\.?|PSJ\\.?|TEL[ÉE]FONO|CEL\\.?|EMAIL|E-MAIL|CORREO|WEB|HTTP|WWW\\.|FACTURA|BOLETA|NOTA\\s+DE|GU[ÍI]A\\s+DE|ORDEN\\s+DE|RECIBO|R\\.?U\\.?C\\.?|FECHA|MONEDA|DESCRIPCI[ÓO]N|CANT\\.?|SUB\\s*TOTAL|TOTAL|IGV|SON:|REPRESENTACI[ÓO]N\\s+IMPRESA|REPORTE\\s+DE\\s+COMPROBANTE|DATOS\\s+DEL\\s+|TIPO\\s+DE\\s+(?:COMPROBANTE|DOCUMENTO)|N[ÚU]MERO\\b|DOMICILIO\\s+FISCAL|DIRECCI[ÓO]N\\b|SERIE\\b|DETALLE\\b|::|\\d{1,2}[/\\-.]\\d{1,2}[/\\-.]\\d{2,4}).*$"
    );

    private static final Pattern DATE_NUMERIC_PATTERN = Pattern.compile(
            "\\b(\\d{2})[/\\-.](\\d{2})[/\\-.](\\d{4})\\b|\\b(\\d{4})-(\\d{2})-(\\d{2})\\b"
    );
    private static final Pattern DATE_TEXTUAL_PATTERN = Pattern.compile(
            "(?iu)\\b(\\d{1,2})\\s+(?:DE\\s+)?([A-Z]{3,12})\\s+(?:DE[L]?\\s+)?(\\d{4})\\b"
    );
    private static final Pattern DATE_EMISION_LINE_PATTERN = Pattern.compile(
            "(?iu).*(?:FECHA\\s*(?:DE\\s*)?EMISI[ÓO]N|F\\.?\\s*EMISI[ÓO]N|FECHA\\s*EMISI[ÓO]N|EMITIDO\\s*EL|\\bFECHA\\b\\s*[:\\-]).*"
    );

    private static final String AMOUNT_VALUE_GROUP =
            "([0-9]{1,3}(?:[.,\\s][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)";
    private static final String CURRENCY_PREFIX = "(?:S/\\.?|PEN|USD|US\\$|\\$|EUR|€)?";

    private static final Pattern BASE_AMOUNT_PATTERN = Pattern.compile(
            "(?:OP\\.?\\s*GRAVADA|OPERACION(?:ES)?\\s*GRAVADA(?:S)?|BASE\\s+IMPONIBLE|VALOR\\s+(?:DE\\s+)?VENTA(?:\\s+GRAVAD[OA])?|SUB\\s*TOTAL)"
                    + "[\\s.:\\-]*" + CURRENCY_PREFIX + "\\s*" + AMOUNT_VALUE_GROUP
    );
    private static final Pattern NON_TAXED_BASE_AMOUNT_PATTERN = Pattern.compile(
            "(?:OP\\.?\\s*(?:INAFECTA|EXONERADA)|OPERACION(?:ES)?\\s*(?:INAFECTA|EXONERADA)S?|VALOR\\s+(?:DE\\s+)?VENTA\\s+(?:INAFECT[OA]|EXONERAD[OA]))"
                    + "[\\s.:\\-]*" + CURRENCY_PREFIX + "\\s*" + AMOUNT_VALUE_GROUP
    );
    private static final Pattern IGV_AMOUNT_PATTERN = Pattern.compile(
            "\\bI\\.?G\\.?V\\.?\\b(?:\\s*\\(?\\s*18\\s*%?\\s*\\)?|\\s*18\\s*%?)?[\\s.:\\-]*"
                    + CURRENCY_PREFIX + "\\s*" + AMOUNT_VALUE_GROUP
    );
    private static final Pattern TOTAL_AMOUNT_PATTERN = Pattern.compile(
            "(?:IMPORTE\\s+TOTAL|TOTAL\\s+A\\s+PAGAR|TOTAL\\s+VENTA|\\bTOTAL\\b)"
                    + "[\\s.:\\-]*" + CURRENCY_PREFIX + "\\s*" + AMOUNT_VALUE_GROUP
    );
    private static final Pattern WORD_PEN_PATTERN = Pattern.compile("\\bPEN\\b");
    private static final Pattern WORD_USD_PATTERN = Pattern.compile("\\bUSD\\b");
    private static final Pattern WORD_EUR_PATTERN = Pattern.compile("\\bEUR\\b");
    private static final Pattern DOLLAR_AMOUNT_SIGN_PATTERN = Pattern.compile("(?:^|[\\s:])\\$\\s*[0-9]");

    private static final Map<String, Integer> SPANISH_MONTHS = Map.ofEntries(
            Map.entry("ENE", 1), Map.entry("ENERO", 1),
            Map.entry("FEB", 2), Map.entry("FEBRERO", 2),
            Map.entry("MAR", 3), Map.entry("MARZO", 3),
            Map.entry("ABR", 4), Map.entry("ABRIL", 4),
            Map.entry("MAY", 5), Map.entry("MAYO", 5),
            Map.entry("JUN", 6), Map.entry("JUNIO", 6),
            Map.entry("JUL", 7), Map.entry("JULIO", 7),
            Map.entry("AGO", 8), Map.entry("AGOSTO", 8),
            Map.entry("SET", 9), Map.entry("SEP", 9), Map.entry("SETIEMBRE", 9), Map.entry("SEPTIEMBRE", 9),
            Map.entry("OCT", 10), Map.entry("OCTUBRE", 10),
            Map.entry("NOV", 11), Map.entry("NOVIEMBRE", 11),
            Map.entry("DIC", 12), Map.entry("DICIEMBRE", 12)
    );

    public ExtractedMetadata extraer(OcrExtractionResult ocrResult) {
        String rawText = ocrResult != null && ocrResult.textoExtraido() != null ? ocrResult.textoExtraido() : "";
        MetodoExtraccionOcr metodo = ocrResult != null ? ocrResult.metodoExtraccion() : MetodoExtraccionOcr.NINGUNO;
        BigDecimal confianzaOcr = ocrResult != null ? ocrResult.confianzaPromedio() : null;

        List<String> lines = splitNormalizedLines(rawText);
        int clientBoundary = findClientBoundary(lines);
        List<String> emisorLines = lines.subList(0, clientBoundary);
        List<String> clienteLines = extractClientWindow(lines, clientBoundary);

        Map<String, Double> confidences = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();

        if (rawText.isBlank()) {
            warnings.add("No se obtuvo texto legible del documento.");
        } else if (metodo == MetodoExtraccionOcr.OCR_TESSERACT
                && confianzaOcr != null
                && confianzaOcr.compareTo(BigDecimal.valueOf(70)) < 0) {
            warnings.add("Confianza OCR baja (" + confianzaOcr + "%). Revisa los datos sugeridos.");
        }

        NumberPair seriesResult = extractSerieAndCorrelativo(lines, rawText, warnings);
        String tipoDetectado = detectTipoDocumento(lines, seriesResult.serie(), confidences);
        String categoriaCodigo = mapCategoriaCodigo(tipoDetectado);

        RucMatch rucEmisorMatch = extractRucEmisor(emisorLines);
        if (rucEmisorMatch.ruc() != null) {
            confidences.put("rucEmisor", rucEmisorMatch.valido() ? rucEmisorMatch.confidence() : 0.45);
            if (!rucEmisorMatch.valido()) {
                warnings.add("El RUC emisor detectado no supera la validación SUNAT (posible error OCR).");
            }
        }

        String razonSocialEmisor = extractRazonSocialEmisor(emisorLines, rucEmisorMatch.ruc(), confidences);
        ClientMatch cliente = extractCliente(clienteLines, lines, rucEmisorMatch.ruc(), confidences);
        LocalDate fechaEmision = extractFechaEmision(lines, rawText, confidences, warnings);
        String moneda = detectMoneda(rawText, confidences);
        AmountResult amounts = extractAmounts(lines, confidences, warnings);

        if (seriesResult.serie() != null) {
            confidences.put("serie", seriesResult.confidence());
            confidences.put("correlativo", seriesResult.confidence());
            confidences.put("numeroDocumento", seriesResult.confidence());
        }

        List<String> reconocidos = new ArrayList<>();
        List<String> noReconocidos = new ArrayList<>();
        trackField("tipoDocumentoDetectado", tipoDetectado != null, reconocidos, noReconocidos);
        trackField("rucEmisor", rucEmisorMatch.ruc() != null, reconocidos, noReconocidos);
        trackField("razonSocialEmisor", razonSocialEmisor != null, reconocidos, noReconocidos);
        trackField("serie", seriesResult.serie() != null, reconocidos, noReconocidos);
        trackField("correlativo", seriesResult.correlativo() != null, reconocidos, noReconocidos);
        trackField("fechaEmision", fechaEmision != null, reconocidos, noReconocidos);
        trackField("moneda", moneda != null, reconocidos, noReconocidos);
        trackField("baseImponible", amounts.baseImponible() != null, reconocidos, noReconocidos);
        trackField("igv", amounts.igv() != null, reconocidos, noReconocidos);
        trackField("importeTotal", amounts.importeTotal() != null, reconocidos, noReconocidos);
        trackField("clienteNumeroDocumento", cliente.numeroDocumento() != null, reconocidos, noReconocidos);
        trackField("clienteNombre", cliente.nombre() != null, reconocidos, noReconocidos);

        return new ExtractedMetadata(
                metodo,
                confianzaOcr,
                tipoDetectado,
                categoriaCodigo,
                rucEmisorMatch.ruc(),
                rucEmisorMatch.ruc() != null ? rucEmisorMatch.valido() : null,
                razonSocialEmisor,
                seriesResult.serie(),
                seriesResult.correlativo(),
                seriesResult.numeroDocumento(),
                fechaEmision,
                moneda,
                amounts.baseImponible(),
                amounts.igv(),
                amounts.importeTotal(),
                cliente.tipoDocumento(),
                cliente.numeroDocumento(),
                cliente.nombre(),
                List.copyOf(reconocidos),
                List.copyOf(noReconocidos),
                Map.copyOf(confidences),
                List.copyOf(new LinkedHashSet<>(warnings))
        );
    }

    public boolean esRucValidoSunat(String ruc) {
        if (ruc == null || !ruc.matches("\\d{11}")) {
            return false;
        }
        if (!RUC_PREFIJOS_VALIDOS.contains(ruc.substring(0, 2))) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            sum += (ruc.charAt(i) - '0') * RUC_PESOS[i];
        }
        int expected = 11 - (sum % 11);
        if (expected == 10) {
            expected = 0;
        } else if (expected == 11) {
            expected = 1;
        }
        return (ruc.charAt(10) - '0') == expected;
    }

    private List<String> splitNormalizedLines(String rawText) {
        List<String> result = new ArrayList<>();
        if (rawText == null || rawText.isBlank()) {
            return result;
        }
        for (String line : rawText.split("\\R+")) {
            String cleaned = line.replaceAll("[\\t\\u00A0 ]+", " ").trim();
            if (!cleaned.isEmpty()) {
                result.add(cleaned);
            }
        }
        return result;
    }

    private int findClientBoundary(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (CLIENT_BOUNDARY_PATTERN.matcher(lines.get(i)).matches()) {
                return i;
            }
        }
        return lines.size();
    }

    private List<String> extractClientWindow(List<String> lines, int boundary) {
        if (boundary >= lines.size()) {
            return List.of();
        }
        int end = Math.min(lines.size(), boundary + 7);
        for (int i = boundary + 1; i < end; i++) {
            String upper = normalizeAsciiUpper(lines.get(i));
            if (upper.startsWith("CANT")
                    || upper.startsWith("DESCRIPCION")
                    || upper.startsWith("CODIGO")
                    || upper.startsWith("DETALLE")) {
                return lines.subList(boundary, i);
            }
        }
        return lines.subList(boundary, end);
    }

    private String detectTipoDocumento(List<String> lines, String serie, Map<String, Double> confidences) {
        String headerScope = String.join(" ", lines.subList(0, Math.min(lines.size(), 16)));
        String upper = normalizeAsciiUpper(headerScope);

        if (upper.contains("NOTA DE CREDITO")) {
            confidences.put("tipoDocumentoDetectado", 0.95);
            return "NOTA_CREDITO";
        }
        if (upper.contains("NOTA DE DEBITO")) {
            confidences.put("tipoDocumentoDetectado", 0.95);
            return "NOTA_DEBITO";
        }
        if (upper.contains("RECIBO POR HONORARIOS")) {
            confidences.put("tipoDocumentoDetectado", 0.95);
            return "RECIBO_HONORARIOS";
        }
        if (upper.contains("FACTURA ELECTRONICA")) {
            confidences.put("tipoDocumentoDetectado", 0.98);
            return "FACTURA_ELECTRONICA";
        }
        if (upper.contains("BOLETA DE VENTA")) {
            confidences.put("tipoDocumentoDetectado", 0.95);
            return "BOLETA_VENTA";
        }
        if (upper.contains("ORDEN DE COMPRA")) {
            confidences.put("tipoDocumentoDetectado", 0.92);
            return "ORDEN_COMPRA";
        }
        if (upper.contains("GUIA DE REMISION")) {
            confidences.put("tipoDocumentoDetectado", 0.92);
            return "GUIA_REMISION";
        }
        if (upper.contains("FACTURA")) {
            confidences.put("tipoDocumentoDetectado", 0.9);
            return "FACTURA";
        }
        if (serie != null) {
            if (serie.startsWith("F")) {
                confidences.put("tipoDocumentoDetectado", 0.72);
                return "FACTURA_ELECTRONICA";
            }
            if (serie.startsWith("B")) {
                confidences.put("tipoDocumentoDetectado", 0.72);
                return "BOLETA_VENTA";
            }
            if (serie.startsWith("E")) {
                confidences.put("tipoDocumentoDetectado", 0.65);
                return "RECIBO_HONORARIOS";
            }
        }
        return null;
    }

    private String mapCategoriaCodigo(String tipoDocumentoDetectado) {
        if (tipoDocumentoDetectado == null) {
            return null;
        }
        return "ORDEN_COMPRA".equals(tipoDocumentoDetectado) ? "ORDC" : "FACT";
    }

    private NumberPair extractSerieAndCorrelativo(List<String> lines, String rawText, List<String> warnings) {
        Map<String, NumberPair> uniqueCandidates = new LinkedHashMap<>();

        for (String line : lines) {
            Matcher elec = ELECTRONIC_SERIES_PATTERN.matcher(line);
            while (elec.find()) {
                String rawSerie = elec.group(1).toUpperCase(Locale.ROOT);
                String serie = normalizeSeriesOcrLookalikes(rawSerie);
                String corr = elec.group(2).toUpperCase(Locale.ROOT).replace('O', '0');
                if (!corr.isEmpty() && containsDigit(serie)) {
                    String key = serie + "-" + Long.parseLong(corr);
                    uniqueCandidates.putIfAbsent(key, new NumberPair(serie, corr, serie + "-" + corr, 0.95));
                }
            }
        }

        if (uniqueCandidates.isEmpty()) {
            Matcher numeric = LABELED_NUMERIC_SERIES_PATTERN.matcher(rawText);
            while (numeric.find()) {
                int endIdx = numeric.end(2);
                if (endIdx < rawText.length() && (rawText.charAt(endIdx) == '-' || rawText.charAt(endIdx) == '/')) {
                    continue;
                }
                String serie = numeric.group(1);
                String corr = numeric.group(2);
                String key = serie + "-" + Long.parseLong(corr);
                uniqueCandidates.putIfAbsent(key, new NumberPair(serie, corr, serie + "-" + corr, 0.85));
            }
        }

        if (uniqueCandidates.isEmpty()) {
            return new NumberPair(null, null, null, 0.0);
        }
        if (uniqueCandidates.size() > 1) {
            warnings.add("Se detectaron múltiples números de comprobante. Verifica la serie y correlativo sugeridos.");
        }
        return uniqueCandidates.values().iterator().next();
    }

    private String normalizeSeriesOcrLookalikes(String rawSerie) {
        if (rawSerie == null || rawSerie.length() < 3) {
            return rawSerie;
        }
        char[] chars = rawSerie.toCharArray();
        for (int i = 2; i < chars.length; i++) {
            if (chars[i] == 'O') {
                chars[i] = '0';
            }
        }
        return new String(chars);
    }

    private boolean containsDigit(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private String stripLeadingPunctuation(String text) {
        return text == null ? "" : text.replaceFirst("^[\\s:|\\-;.,]+", "").trim();
    }

    private RucMatch extractRucEmisor(List<String> emisorLines) {
        String emisorText = String.join("\n", emisorLines);

        RucMatch labeledValid = findFirstValidRuc(LABELED_RUC_PATTERN.matcher(emisorText), 0.98);
        if (labeledValid != null) {
            return labeledValid;
        }

        // Si existe RUC explícitamente etiquetado con dígito verificador fallido, priorizarlo y advertir error OCR
        Matcher labeledAny = LABELED_RUC_PATTERN.matcher(emisorText);
        while (labeledAny.find()) {
            String candidate = labeledAny.group(1);
            if (RUC_PREFIJOS_VALIDOS.contains(candidate.substring(0, 2))) {
                return new RucMatch(candidate, false, 0.45);
            }
        }

        RucMatch unlabeledValid = findFirstValidRuc(UNLABELED_RUC_PATTERN.matcher(emisorText), 0.82);
        if (unlabeledValid != null) {
            return unlabeledValid;
        }
        return new RucMatch(null, false, 0.0);
    }

    private RucMatch findFirstValidRuc(Matcher matcher, double confidence) {
        while (matcher.find()) {
            String candidate = matcher.group(1);
            if (esRucValidoSunat(candidate)) {
                return new RucMatch(candidate, true, confidence);
            }
        }
        return null;
    }

    private String extractRazonSocialEmisor(
            List<String> emisorLines,
            String rucEmisor,
            Map<String, Double> confidences
    ) {
        for (int i = 0; i < emisorLines.size(); i++) {
            String line = emisorLines.get(i);
            Matcher labeledMatcher = LABELED_RAZON_SOCIAL_PATTERN.matcher(line);
            if (labeledMatcher.find()) {
                String clean = stripRucSuffix(stripLeadingPunctuation(labeledMatcher.group(1)));
                if (!clean.isEmpty() && !IGNORE_ISSUER_LINE_PATTERN.matcher(clean).matches()) {
                    confidences.put("razonSocialEmisor", 0.94);
                    return truncate(clean, 180);
                }
            }
            if (LABELED_RAZON_SOCIAL_HEADER_PATTERN.matcher(line).matches() && i + 1 < emisorLines.size()) {
                String clean = stripRucSuffix(stripLeadingPunctuation(emisorLines.get(i + 1)));
                if (!clean.isEmpty() && !IGNORE_ISSUER_LINE_PATTERN.matcher(clean).matches()) {
                    confidences.put("razonSocialEmisor", 0.88);
                    return truncate(clean, 180);
                }
            }
        }

        for (String line : emisorLines) {
            String clean = stripRucSuffix(line);
            if (!clean.isEmpty()
                    && !IGNORE_ISSUER_LINE_PATTERN.matcher(clean).matches()
                    && LEGAL_SUFFIX_INLINE.matcher(clean).matches()) {
                confidences.put("razonSocialEmisor", 0.92);
                return truncate(clean, 180);
            }
        }

        int rucIndex = -1;
        if (rucEmisor != null) {
            for (int i = 0; i < emisorLines.size(); i++) {
                if (emisorLines.get(i).contains(rucEmisor)) {
                    rucIndex = i;
                    break;
                }
            }
        }

        int limit = rucIndex > 0 ? rucIndex : Math.min(emisorLines.size(), 5);
        for (int i = 0; i < limit; i++) {
            String clean = stripRucSuffix(stripLeadingPunctuation(emisorLines.get(i)));
            if (clean.length() >= 3
                    && clean.matches(".*[A-Za-zÁÉÍÓÚÑáéíóúñ]{3,}.*")
                    && !clean.matches("^[0-9\\s\\-./]+$")
                    && !IGNORE_ISSUER_LINE_PATTERN.matcher(clean).matches()) {
                confidences.put("razonSocialEmisor", 0.72);
                return truncate(clean, 180);
            }
        }
        return null;
    }

    private ClientMatch extractCliente(
            List<String> clienteLines,
            List<String> allLines,
            String rucEmisor,
            Map<String, Double> confidences
    ) {
        String clienteName = null;
        String tipoDoc = null;
        String numDoc = null;

        String clienteBlock = String.join("\n", clienteLines);
        for (int i = 0; i < clienteLines.size(); i++) {
            String line = clienteLines.get(i);
            if (clienteName == null) {
                Matcher razonMatcher = LABELED_RAZON_SOCIAL_PATTERN.matcher(line);
                if (razonMatcher.find()) {
                    String candidate = cleanClientName(stripLeadingPunctuation(razonMatcher.group(1)));
                    if (!isIgnoredClientToken(candidate)) {
                        clienteName = candidate;
                        confidences.put("clienteNombre", 0.92);
                        continue;
                    }
                }
                if (LABELED_RAZON_SOCIAL_HEADER_PATTERN.matcher(line).matches() && i + 1 < clienteLines.size()) {
                    String candidate = cleanClientName(stripLeadingPunctuation(clienteLines.get(i + 1)));
                    if (!isIgnoredClientToken(candidate)) {
                        clienteName = candidate;
                        confidences.put("clienteNombre", 0.86);
                        continue;
                    }
                }
            }

            Matcher m = CLIENT_NAME_PATTERN.matcher(line);
            if (m.find() && clienteName == null) {
                String candidate = cleanClientName(stripLeadingPunctuation(m.group(1)));
                if (!isIgnoredClientToken(candidate)) {
                    clienteName = candidate;
                    confidences.put("clienteNombre", 0.88);
                } else if (i + 1 < clienteLines.size()) {
                    String nextCandidate = cleanClientName(stripLeadingPunctuation(clienteLines.get(i + 1)));
                    if (!isIgnoredClientToken(nextCandidate)) {
                        clienteName = nextCandidate;
                        confidences.put("clienteNombre", 0.78);
                    }
                }
            }
        }

        String searchBlock = clienteBlock.isEmpty() ? String.join("\n", allLines) : clienteBlock;
        Matcher rucMatcher = CLIENT_LABELED_RUC_PATTERN.matcher(searchBlock);
        while (rucMatcher.find()) {
            String candidate = rucMatcher.group(1);
            if (!candidate.equals(rucEmisor) && esRucValidoSunat(candidate)) {
                tipoDoc = "RUC";
                numDoc = candidate;
                confidences.put("clienteNumeroDocumento", 0.92);
                break;
            }
        }

        if (numDoc == null && !clienteBlock.isEmpty()) {
            Matcher unlabeled = UNLABELED_RUC_PATTERN.matcher(clienteBlock);
            while (unlabeled.find()) {
                String candidate = unlabeled.group(1);
                if (!candidate.equals(rucEmisor) && esRucValidoSunat(candidate)) {
                    tipoDoc = "RUC";
                    numDoc = candidate;
                    confidences.put("clienteNumeroDocumento", 0.80);
                    break;
                }
            }
        }

        if (numDoc == null) {
            Matcher dniMatcher = DNI_PATTERN.matcher(searchBlock);
            if (dniMatcher.find()) {
                tipoDoc = "DNI";
                numDoc = dniMatcher.group(1);
                confidences.put("clienteNumeroDocumento", 0.90);
            }
        }

        return new ClientMatch(tipoDoc, numDoc, clienteName != null ? truncate(clienteName, 180) : null);
    }

    private LocalDate extractFechaEmision(
            List<String> lines,
            String rawText,
            Map<String, Double> confidences,
            List<String> warnings
    ) {
        boolean sawDateLabel = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String upper = normalizeAsciiUpper(line);
            if (upper.contains("VENCIMIENTO")) {
                continue;
            }
            if (DATE_EMISION_LINE_PATTERN.matcher(upper).matches()) {
                sawDateLabel = true;
                LocalDate parsed = parseFirstDateInText(line);
                if (parsed == null && i + 1 < lines.size()) {
                    parsed = parseFirstDateInText(lines.get(i + 1));
                }
                if (parsed != null) {
                    confidences.put("fechaEmision", 0.94);
                    return parsed;
                }
            }
        }

        LocalDate fallback = parseFirstDateInText(rawText);
        if (fallback != null) {
            confidences.put("fechaEmision", 0.70);
            return fallback;
        }
        if (sawDateLabel) {
            warnings.add("Se detectó etiqueta de fecha pero no se pudo interpretar un valor válido.");
        }
        return null;
    }

    private LocalDate parseFirstDateInText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }

        Matcher num = DATE_NUMERIC_PATTERN.matcher(text);
        while (num.find()) {
            try {
                int year;
                int month;
                int day;
                if (num.group(1) != null) {
                    day = Integer.parseInt(num.group(1));
                    month = Integer.parseInt(num.group(2));
                    year = Integer.parseInt(num.group(3));
                } else {
                    year = Integer.parseInt(num.group(4));
                    month = Integer.parseInt(num.group(5));
                    day = Integer.parseInt(num.group(6));
                }
                LocalDate date = LocalDate.of(year, month, day);
                if (isReasonableDate(date)) {
                    return date;
                }
            } catch (DateTimeException | NumberFormatException ignored) {
            }
        }

        Matcher txt = DATE_TEXTUAL_PATTERN.matcher(normalizeAsciiUpper(text));
        while (txt.find()) {
            try {
                int day = Integer.parseInt(txt.group(1));
                Integer month = SPANISH_MONTHS.get(txt.group(2));
                int year = Integer.parseInt(txt.group(3));
                if (month != null) {
                    LocalDate date = LocalDate.of(year, month, day);
                    if (isReasonableDate(date)) {
                        return date;
                    }
                }
            } catch (DateTimeException | NumberFormatException ignored) {
            }
        }
        return null;
    }

    private boolean isReasonableDate(LocalDate date) {
        int currentYear = LocalDate.now().getYear();
        return date.getYear() >= 1990 && date.getYear() <= currentYear + 1;
    }

    private String detectMoneda(String rawText, Map<String, Double> confidences) {
        String upper = normalizeAsciiUpper(rawText);
        if (upper.contains("SOLES")
                || upper.contains("S/")
                || upper.contains("S/.")
                || WORD_PEN_PATTERN.matcher(upper).find()) {
            confidences.put("moneda", 0.92);
            return "PEN";
        }
        if (upper.contains("DOLAR")
                || upper.contains("US$")
                || WORD_USD_PATTERN.matcher(upper).find()
                || DOLLAR_AMOUNT_SIGN_PATTERN.matcher(upper).find()) {
            confidences.put("moneda", 0.92);
            return "USD";
        }
        if (upper.contains("EUROS") || upper.contains("€") || WORD_EUR_PATTERN.matcher(upper).find()) {
            confidences.put("moneda", 0.90);
            return "EUR";
        }
        return null;
    }

    private AmountResult extractAmounts(
            List<String> lines,
            Map<String, Double> confidences,
            List<String> warnings
    ) {
        BigDecimal base = null;
        BigDecimal nonTaxedBase = null;
        BigDecimal igv = null;
        BigDecimal total = null;

        for (String line : lines) {
            String upper = normalizeAsciiUpper(line);

            BigDecimal matchedBase = findLastLabeledAmount(BASE_AMOUNT_PATTERN, upper);
            if (matchedBase != null && (base == null
                    || (base.compareTo(BigDecimal.ZERO) == 0 && matchedBase.compareTo(BigDecimal.ZERO) > 0))) {
                base = matchedBase;
                confidences.put("baseImponible", 0.90);
            }

            BigDecimal matchedNonTaxed = findLastLabeledAmount(NON_TAXED_BASE_AMOUNT_PATTERN, upper);
            if (matchedNonTaxed != null && matchedNonTaxed.compareTo(BigDecimal.ZERO) > 0 && nonTaxedBase == null) {
                nonTaxedBase = matchedNonTaxed;
            }

            BigDecimal matchedIgv = findLastLabeledAmount(IGV_AMOUNT_PATTERN, upper);
            if (matchedIgv != null && (igv == null
                    || (igv.compareTo(BigDecimal.ZERO) == 0 && matchedIgv.compareTo(BigDecimal.ZERO) > 0))) {
                igv = matchedIgv;
                confidences.put("igv", 0.90);
            }

            if (!upper.contains("EXONERAD") && !upper.contains("INAFECT")) {
                String cleanForTotal = upper
                        .replaceAll("SUB\\s*TOTAL[^0-9\\n]*[0-9., ]*", " ")
                        .trim();
                BigDecimal matchedTotal = findLastLabeledAmount(TOTAL_AMOUNT_PATTERN, cleanForTotal);
                if (matchedTotal != null && (total == null
                        || (total.compareTo(BigDecimal.ZERO) == 0 && matchedTotal.compareTo(BigDecimal.ZERO) > 0))) {
                    total = matchedTotal;
                    confidences.put("importeTotal", 0.92);
                }
            }
        }

        if ((base == null || base.compareTo(BigDecimal.ZERO) == 0) && nonTaxedBase != null) {
            base = nonTaxedBase;
            confidences.put("baseImponible", 0.90);
        }

        if (base != null && igv != null && total != null) {
            BigDecimal diff = base.add(igv).subtract(total).abs();
            if (diff.compareTo(new BigDecimal("0.05")) > 0) {
                confidences.put("baseImponible", 0.60);
                confidences.put("igv", 0.60);
                confidences.put("importeTotal", 0.60);
                warnings.add("La suma de base imponible e IGV no coincide exactamente con el importe total.");
            }
        }

        return new AmountResult(base, igv, total);
    }

    private BigDecimal findLastLabeledAmount(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        BigDecimal found = null;
        while (matcher.find()) {
            BigDecimal parsed = normalizeAmount(matcher.group(1));
            if (parsed != null) {
                found = parsed;
            }
        }
        return found;
    }

    BigDecimal normalizeAmount(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return null;
        }
        String compact = rawToken.replace(" ", "").trim();
        int lastDot = compact.lastIndexOf('.');
        int lastComma = compact.lastIndexOf(',');

        String normalized;
        if (lastDot >= 0 && lastComma >= 0) {
            if (lastComma > lastDot) {
                normalized = compact.replace(".", "").replace(",", ".");
            } else {
                normalized = compact.replace(",", "");
            }
        } else if (lastComma >= 0) {
            int decimals = compact.length() - lastComma - 1;
            normalized = (decimals <= 2) ? compact.replace(",", ".") : compact.replace(",", "");
        } else {
            normalized = compact;
        }

        try {
            BigDecimal value = new BigDecimal(normalized);
            if (value.compareTo(BigDecimal.ZERO) < 0) {
                return null;
            }
            return value.setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String stripRucSuffix(String line) {
        return line.replaceAll("(?iu)\\s*R\\.?\\s*U\\.?\\s*C\\.?\\s*[:\\-]?\\s*[0-9]{11}.*$", "").trim();
    }

    private String cleanClientName(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
                .replaceAll("(?iu)\\s+(?:R\\.?\\s*U\\.?\\s*C\\.?|D\\.?\\s*N\\.?\\s*I\\.?|FECHA|DIRECCI[ÓO]N|MONEDA)\\b.*$", "")
                .trim();
    }

    private boolean isIgnoredClientToken(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return true;
        }
        String upper = candidate.trim().toUpperCase(Locale.ROOT);
        return "RUC".equals(upper)
                || "DNI".equals(upper)
                || "CE".equals(upper)
                || "PASAPORTE".equals(upper)
                || IGNORE_ISSUER_LINE_PATTERN.matcher(candidate).matches();
    }

    private String normalizeAsciiUpper(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return normalized.toUpperCase(Locale.ROOT);
    }

    private String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen).trim();
    }

    private void trackField(String field, boolean recognized, List<String> reconocidos, List<String> noReconocidos) {
        if (recognized) {
            reconocidos.add(field);
        } else {
            noReconocidos.add(field);
        }
    }

    private record NumberPair(String serie, String correlativo, String numeroDocumento, double confidence) {
    }

    private record RucMatch(String ruc, boolean valido, double confidence) {
    }

    private record ClientMatch(String tipoDocumento, String numeroDocumento, String nombre) {
    }

    private record AmountResult(BigDecimal baseImponible, BigDecimal igv, BigDecimal importeTotal) {
    }

    public record ExtractedMetadata(
            MetodoExtraccionOcr metodoExtraccion,
            BigDecimal confianzaOcrPromedio,
            String tipoDocumentoDetectado,
            String categoriaSugeridaCodigo,
            String rucEmisor,
            Boolean rucEmisorValido,
            String razonSocialEmisor,
            String serie,
            String correlativo,
            String numeroDocumento,
            LocalDate fechaEmision,
            String moneda,
            BigDecimal baseImponible,
            BigDecimal igv,
            BigDecimal importeTotal,
            String clienteTipoDocumento,
            String clienteNumeroDocumento,
            String clienteNombre,
            List<String> camposReconocidos,
            List<String> camposNoReconocidos,
            Map<String, Double> confianzaPorCampo,
            List<String> advertencias
    ) {
        public DocumentoMetadataSugeridaResponse toResponse(String analysisId, String sha256) {
            return new DocumentoMetadataSugeridaResponse(
                    analysisId,
                    sha256,
                    metodoExtraccion,
                    confianzaOcrPromedio,
                    tipoDocumentoDetectado,
                    categoriaSugeridaCodigo,
                    rucEmisor,
                    rucEmisorValido,
                    razonSocialEmisor,
                    serie,
                    correlativo,
                    numeroDocumento,
                    fechaEmision,
                    moneda,
                    baseImponible,
                    igv,
                    importeTotal,
                    clienteTipoDocumento,
                    clienteNumeroDocumento,
                    clienteNombre,
                    camposReconocidos,
                    camposNoReconocidos,
                    confianzaPorCampo,
                    advertencias
            );
        }
    }
}
