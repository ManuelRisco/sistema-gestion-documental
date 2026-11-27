package com.tecnofilm.gestiondocumental.storage;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.exception.BusinessRuleException;
import com.tecnofilm.gestiondocumental.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageServiceUnitTest {

    @TempDir
    Path tempDir;

    private FileStorageService storageService;
    private FileValidationService validationService;
    private Sha256Service sha256Service;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getStorage().setBasePath(tempDir.resolve("repo").toString());
        props.getStorage().setQuarantinePath(tempDir.resolve("cuarentena").toString());
        props.getStorage().setMaxFileSizeMb(1);
        props.getStorage().setMaxZipUncompressedMb(1);
        props.getStorage().setMaxZipEntries(50);
        props.getStorage().setMaxZipRatio(50);

        storageService = new FileStorageService(props);
        validationService = new FileValidationService(props);
        sha256Service = new Sha256Service();
    }

    @Test
    void deberiaAlmacenarArchivoConUuidYPrevenirPathTraversal() throws IOException {
        byte[] pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("archivo", "contrato.pdf", "application/octet-stream", pdfBytes);

        ValidatedFileInfo validated = validationService.validate(file);
        String sha256 = sha256Service.calculate(file);
        StoredFileInfo stored = storageService.store(file, validated, sha256);

        assertThat(stored.tipoMimeReal()).isEqualTo("application/pdf");
        assertThat(stored.nombreInterno()).endsWith(".pdf").isNotEqualTo("contrato.pdf");
        assertThat(stored.rutaRelativa()).matches("^\\d{4}/\\d{2}/[0-9a-f-]+\\.pdf$");
        assertThat(Files.exists(storageService.resolveSafePath(stored.rutaRelativa()))).isTrue();
        assertThat(storageService.loadAsResource(stored.rutaRelativa()).exists()).isTrue();

        assertThatThrownBy(() -> storageService.resolveSafePath("../secreto.pdf"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> storageService.resolveSafePath("2026/11/../../etc/passwd"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> storageService.resolveSafePath("C:/Windows/win.ini"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> storageService.resolveSafePath("2026\\11\\test.pdf"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> storageService.loadAsResource("2026/11/inexistente.pdf"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deberiaRechazarExtensionesYMimesManipuladosYZipInseguros() throws IOException {
        MockMultipartFile exeAsPdf = new MockMultipartFile(
                "archivo", "malware.pdf", "application/pdf",
                new byte[]{0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00}
        );
        assertThatThrownBy(() -> validationService.validate(exeAsPdf))
                .isInstanceOf(BusinessRuleException.class);

        MockMultipartFile htmlAsPng = new MockMultipartFile(
                "archivo", "xss.png", "image/png",
                "<!DOCTYPE html><html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> validationService.validate(htmlAsPng))
                .isInstanceOf(BusinessRuleException.class);

        byte[] zipGenerico = crearZip(new String[][]{{"readme.txt", "no es docx"}});
        MockMultipartFile zipAsDocx = new MockMultipartFile(
                "archivo", "falso.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                zipGenerico
        );
        assertThatThrownBy(() -> validationService.validate(zipAsDocx))
                .isInstanceOf(BusinessRuleException.class);

        byte[] docxValido = crearZip(new String[][]{
                {"[Content_Types].xml", "<Types/>"},
                {"word/document.xml", "<w:document/>"}
        });
        MockMultipartFile docx = new MockMultipartFile(
                "archivo", "valido.docx", "application/octet-stream", docxValido);
        ValidatedFileInfo ok = validationService.validate(docx);
        assertThat(ok.tipoMimeReal())
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    private byte[] crearZip(String[][] entries) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (String[] entry : entries) {
                zos.putNextEntry(new ZipEntry(entry[0]));
                zos.write(entry[1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }
}
