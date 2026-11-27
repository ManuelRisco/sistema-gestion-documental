package com.tecnofilm.gestiondocumental.storage.antivirus;

import com.tecnofilm.gestiondocumental.config.AppProperties;
import com.tecnofilm.gestiondocumental.entity.enums.EstadoAntivirus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Conector TCP para ClamAV (clmd) usando el protocolo INSTREAM.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.antivirus.enabled", havingValue = "true")
public class ClamAvAntivirusScanner implements AntivirusScanner {

    private static final int CHUNK_SIZE = 8192;

    private final AppProperties appProperties;

    @Override
    public AntivirusScanResult scan(Path filePath, String originalFilename) {
        AppProperties.Antivirus cfg = appProperties.getAntivirus();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(cfg.getClamavHost(), cfg.getClamavPort()), cfg.getTimeoutMs());
            socket.setSoTimeout(cfg.getTimeoutMs());

            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                 InputStream fileIn = Files.newInputStream(filePath);
                 InputStream sockIn = socket.getInputStream()) {

                out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
                byte[] buffer = new byte[CHUNK_SIZE];
                int read;
                while ((read = fileIn.read(buffer)) != -1) {
                    out.writeInt(read);
                    out.write(buffer, 0, read);
                }
                out.writeInt(0);
                out.flush();

                String reply = readReply(sockIn);
                if (reply.endsWith("OK")) {
                    return new AntivirusScanResult(EstadoAntivirus.LIMPIO, "ClamAV: limpio");
                }
                if (reply.contains("FOUND")) {
                    return new AntivirusScanResult(EstadoAntivirus.INFECTADO, "ClamAV: " + reply);
                }
                return new AntivirusScanResult(EstadoAntivirus.ERROR, "Respuesta inesperada de ClamAV: " + reply);
            }
        } catch (IOException ex) {
            log.error("Error comunicando con ClamAV para {}: {}", originalFilename, ex.getMessage());
            return new AntivirusScanResult(EstadoAntivirus.ERROR, "Motor antivirus no disponible: " + ex.getMessage());
        }
    }

    @Override
    public boolean isOperational() {
        AppProperties.Antivirus cfg = appProperties.getAntivirus();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(cfg.getClamavHost(), cfg.getClamavPort()), cfg.getTimeoutMs());
            socket.setSoTimeout(cfg.getTimeoutMs());
            socket.getOutputStream().write("zPING\0".getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            String reply = readReply(socket.getInputStream());
            return "PONG".equals(reply);
        } catch (IOException ex) {
            return false;
        }
    }

    private String readReply(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1 && b != 0) {
            baos.write(b);
        }
        return baos.toString(StandardCharsets.UTF_8).trim();
    }
}
