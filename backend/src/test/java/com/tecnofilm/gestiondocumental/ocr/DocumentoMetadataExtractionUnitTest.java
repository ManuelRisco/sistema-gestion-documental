package com.tecnofilm.gestiondocumental.ocr;

import com.tecnofilm.gestiondocumental.entity.enums.MetodoExtraccionOcr;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentoMetadataExtractionUnitTest {

    private final DocumentoMetadataExtractionService service = new DocumentoMetadataExtractionService();

    @Test
    void deberiaExtraerDatosCompletosDeFacturaElectronicaPeruana() {
        String factura = """
                TECNOFILM INDUSTRIAL S.A.C.
                Av. Los Frutales 450 - Ate, Lima
                RUC: 20601234565
                FACTURA ELECTRONICA
                F001-00004567
                Fecha de Emisión: 26/11/2026
                Señor(es): COMERCIAL ANDINA S.R.L.
                RUC: 20123456786
                Moneda: SOLES
                Op. Gravada: S/ 1,250.00
                IGV (18%): S/ 225.00
                Importe Total: S/ 1,475.00
                """;

        var meta = service.extraer(new OcrExtractionResult(
                factura, MetodoExtraccionOcr.TEXTO_NATIVO, 1, null));

        assertThat(meta.tipoDocumentoDetectado()).isEqualTo("FACTURA_ELECTRONICA");
        assertThat(meta.categoriaSugeridaCodigo()).isEqualTo("FACT");
        assertThat(meta.rucEmisor()).isEqualTo("20601234565");
        assertThat(meta.rucEmisorValido()).isTrue();
        assertThat(meta.razonSocialEmisor()).isEqualTo("TECNOFILM INDUSTRIAL S.A.C.");
        assertThat(meta.serie()).isEqualTo("F001");
        assertThat(meta.correlativo()).isEqualTo("00004567");
        assertThat(meta.numeroDocumento()).isEqualTo("F001-00004567");
        assertThat(meta.fechaEmision()).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(meta.moneda()).isEqualTo("PEN");
        assertThat(meta.baseImponible()).isEqualByComparingTo(new BigDecimal("1250.00"));
        assertThat(meta.igv()).isEqualByComparingTo(new BigDecimal("225.00"));
        assertThat(meta.importeTotal()).isEqualByComparingTo(new BigDecimal("1475.00"));
        assertThat(meta.clienteTipoDocumento()).isEqualTo("RUC");
        assertThat(meta.clienteNumeroDocumento()).isEqualTo("20123456786");
        assertThat(meta.clienteNombre()).isEqualTo("COMERCIAL ANDINA S.R.L.");
        assertThat(meta.camposNoReconocidos()).isEmpty();
        assertThat(meta.advertencias()).isEmpty();
    }

    @Test
    void deberiaSoportarBoletaConDniFechaTextualYFormatoNumericoEuropeo() {
        String boleta = """
                DISTRIBUIDORA PACIFICO E.I.R.L.
                R.U.C. 20554433228
                BOLETA DE VENTA ELECTRONICA
                B002-000891
                Fecha de Emision: 26 de noviembre de 2026
                Cliente: Juan Perez Gomez
                DNI: 45678901
                Moneda: USD
                Sub Total: US$ 1.250,50
                IGV: US$ 225,09
                Total: US$ 1.475,59
                """;

        var meta = service.extraer(new OcrExtractionResult(
                boleta, MetodoExtraccionOcr.OCR_TESSERACT, 1, BigDecimal.valueOf(88.5)));

        assertThat(meta.tipoDocumentoDetectado()).isEqualTo("BOLETA_VENTA");
        assertThat(meta.rucEmisor()).isEqualTo("20554433228");
        assertThat(meta.rucEmisorValido()).isTrue();
        assertThat(meta.numeroDocumento()).isEqualTo("B002-000891");
        assertThat(meta.fechaEmision()).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(meta.moneda()).isEqualTo("USD");
        assertThat(meta.baseImponible()).isEqualByComparingTo(new BigDecimal("1250.50"));
        assertThat(meta.igv()).isEqualByComparingTo(new BigDecimal("225.09"));
        assertThat(meta.importeTotal()).isEqualByComparingTo(new BigDecimal("1475.59"));
        assertThat(meta.clienteTipoDocumento()).isEqualTo("DNI");
        assertThat(meta.clienteNumeroDocumento()).isEqualTo("45678901");
        assertThat(meta.clienteNombre()).isEqualTo("Juan Perez Gomez");
    }

    @Test
    void deberiaMarcarRucInvalidoYNoInventarCamposAusentes() {
        // 20601234560 tiene prefijo 20 pero dígito verificador incorrecto (debería ser 5).
        // Además 10999888771 sin etiqueta no supera Módulo 11 y no debe tomarse como RUC.
        String parcial = """
                EMPRESA TEST
                Codigo interno: 10999888771
                RUC: 20601234560
                FACTURA
                Fecha de Emisión: 32/13/2026
                Op. Gravada: 100.00
                IGV: 18.00
                Importe Total: 150.00
                """;

        var meta = service.extraer(new OcrExtractionResult(
                parcial, MetodoExtraccionOcr.OCR_TESSERACT, 1, BigDecimal.valueOf(62.0)));

        assertThat(meta.rucEmisor()).isEqualTo("20601234560");
        assertThat(meta.rucEmisorValido()).isFalse();
        assertThat(meta.confianzaPorCampo().get("rucEmisor")).isLessThan(0.6);
        assertThat(meta.fechaEmision()).isNull();
        assertThat(meta.serie()).isNull();
        assertThat(meta.correlativo()).isNull();
        assertThat(meta.moneda()).isNull();
        assertThat(meta.camposNoReconocidos())
                .contains("serie", "correlativo", "fechaEmision", "moneda", "clienteNumeroDocumento", "clienteNombre");
        assertThat(meta.advertencias()).anyMatch(w -> w.contains("validación SUNAT"));
        assertThat(meta.advertencias()).anyMatch(w -> w.contains("no coincide exactamente"));
        assertThat(meta.advertencias()).anyMatch(w -> w.contains("Confianza OCR baja"));
    }

    @Test
    void deberiaDeduplicarSerieYCorrelativoRepetidosYSepararLineaUnica() {
        String texto = """
                FACTURA ELECTRONICA F001-00001234 F001-00001234
                OP. GRAVADA: 200.00 IGV 18%: 36.00 IMPORTE TOTAL: 236.00
                """;

        var meta = service.extraer(new OcrExtractionResult(
                texto, MetodoExtraccionOcr.TEXTO_NATIVO, 1, null));

        assertThat(meta.serie()).isEqualTo("F001");
        assertThat(meta.correlativo()).isEqualTo("00001234");
        assertThat(meta.numeroDocumento()).isEqualTo("F001-00001234");
        assertThat(meta.advertencias()).doesNotContain("Se detectaron múltiples números de comprobante. Verifica la serie y correlativo sugeridos.");
        assertThat(meta.baseImponible()).isEqualByComparingTo(new BigDecimal("200.00"));
        assertThat(meta.igv()).isEqualByComparingTo(new BigDecimal("36.00"));
        assertThat(meta.importeTotal()).isEqualByComparingTo(new BigDecimal("236.00"));
    }

    @Test
    void deberiaExtraerReporteSunatInafectoEnDolares() {
        String reporte = """
                REPORTE DE COMPROBANTE ELECTRÓNICO
                DATOS DEL COMPROBANTE:
                TIPO DE COMPROBANTE : Factura   NÚMERO : FL02-00383801
                FECHA DE EMISIÓN : 2026-08-18   MONEDA : DOLAR AMERICANO
                DATOS DEL EMISOR:
                RUC : 20100053455
                RAZÓN SOCIAL : BANCO INTERNACIONAL DEL PERÚ - INTERBANK
                DOMICILIO FISCAL : Av. Carlos Villarán 140 Urb. Santa Catalina, , LA VICTORIA, , LIMA, PE
                DATOS DEL CLIENTE:
                TIPO DE DOCUMENTO : RUC
                NUMERO DE DOCUMENTO : 20600047842
                RAZÓN SOCIAL : TECNOFILM S.A.C
                DETALLE:
                Descuento Global * $ 0
                Total valor venta gravado $ 0
                Total valor venta inafecto $ 7918.09
                Sumatoria IGV $ 0
                Importe total $ 7918.09
                """;

        var meta = service.extraer(new OcrExtractionResult(
                reporte, MetodoExtraccionOcr.OCR_TESSERACT, 1, new BigDecimal("86.40")));

        assertThat(meta.tipoDocumentoDetectado()).isEqualTo("FACTURA");
        assertThat(meta.rucEmisor()).isEqualTo("20100053455");
        assertThat(meta.rucEmisorValido()).isTrue();
        assertThat(meta.razonSocialEmisor()).isEqualTo("BANCO INTERNACIONAL DEL PERÚ - INTERBANK");
        assertThat(meta.serie()).isEqualTo("FL02");
        assertThat(meta.correlativo()).isEqualTo("00383801");
        assertThat(meta.numeroDocumento()).isEqualTo("FL02-00383801");
        assertThat(meta.fechaEmision()).isEqualTo(LocalDate.of(2026, 8, 18));
        assertThat(meta.moneda()).isEqualTo("USD");
        assertThat(meta.baseImponible()).isEqualByComparingTo(new BigDecimal("7918.09"));
        assertThat(meta.igv()).isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(meta.importeTotal()).isEqualByComparingTo(new BigDecimal("7918.09"));
        assertThat(meta.clienteTipoDocumento()).isEqualTo("RUC");
        assertThat(meta.clienteNumeroDocumento()).isEqualTo("20600047842");
        assertThat(meta.clienteNombre()).isEqualTo("TECNOFILM S.A.C");
        assertThat(meta.advertencias()).isEmpty();
    }

    @Test
    void deberiaNormalizarSerieOcrYEtiquetasSeparadasEnLineas() {
        String noisyOcr = """
                25/11/26, 2:08 p.m.
                REPORTE DE COMPROBANTE ELECTRÓNICO
                TIPO DE COMPROBANTE : Factura   NÚMERO : FLO2-00383801
                FECHA DE EMISIÓN
                DATOS DEL EMISOR:
                RUC : 20100053455
                RAZÓN SOCIAL ; BANCO INTERNACIONAL DEL PERÚ - INTERBANK
                : 2026-08-18 MONEDA : DOLAR AMERICANO
                DATOS DEL CLIENTE:
                NUMERO DE DOCUMENTO : 20600047842
                | RAZÓN SOCIAL
                : TECNOFILM SAC
                """;

        var meta = service.extraer(new OcrExtractionResult(
                noisyOcr, MetodoExtraccionOcr.OCR_TESSERACT, 1, new BigDecimal("83.20")));

        assertThat(meta.razonSocialEmisor()).isEqualTo("BANCO INTERNACIONAL DEL PERÚ - INTERBANK");
        assertThat(meta.serie()).isEqualTo("FL02");
        assertThat(meta.correlativo()).isEqualTo("00383801");
        assertThat(meta.numeroDocumento()).isEqualTo("FL02-00383801");
        assertThat(meta.fechaEmision()).isEqualTo(LocalDate.of(2026, 8, 18));
        assertThat(meta.clienteNumeroDocumento()).isEqualTo("20600047842");
        assertThat(meta.clienteNombre()).isEqualTo("TECNOFILM SAC");
        assertThat(meta.advertencias()).isEmpty();
    }
}
