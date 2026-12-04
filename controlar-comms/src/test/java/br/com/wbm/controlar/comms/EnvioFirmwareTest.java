package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ArquivoFirmware;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Válvula de mentira com as mesmas respostas do setup.ino. */
class EnvioFirmwareTest {
    HttpServer servidor;
    final AtomicReference<byte[]> recebido = new AtomicReference<>();
    int porta;

    @BeforeEach
    void subir() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/serverIndex", t -> {
            byte[] b = "<html>update</html>".getBytes();
            t.sendResponseHeaders(200, b.length);
            t.getResponseBody().write(b);
            t.close();
        });
        servidor.createContext("/update", t -> {
            byte[] corpo = t.getRequestBody().readAllBytes();
            recebido.set(corpo);
            String txt = new String(corpo, StandardCharsets.ISO_8859_1);
            boolean ok = txt.contains("name=\"update\"; filename=\"valvula_");
            byte[] r = (ok ? "OK" : "Arquivo incompativel.").getBytes();
            t.sendResponseHeaders(ok ? 200 : 400, r.length);
            t.getResponseBody().write(r);
            t.close();
        });
        servidor.start();
        porta = servidor.getAddress().getPort();
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    ArquivoFirmware arquivo(Path dir, String nome, int tamanho) throws IOException {
        byte[] b = new byte[tamanho];
        b[0] = (byte) 0xE9;
        b[tamanho - 1] = 0x55;
        Path f = dir.resolve(nome);
        Files.write(f, b);
        return ArquivoFirmware.ler(f);
    }

    @Test
    void localizaAPagina() {
        Optional<URI> base = EnvioFirmware.localizar(List.of("127.0.0.1"), porta, Duration.ofSeconds(2));
        assertEquals(Optional.of(URI.create("http://127.0.0.1:" + porta)), base);
    }

    @Test
    void naoLocalizaPortaFechada() {
        assertTrue(EnvioFirmware.localizar(List.of("127.0.0.1"), 1, Duration.ofMillis(500)).isEmpty());
    }

    @Test
    void enviaArquivoInteiroComProgresso(@TempDir Path dir) throws Exception {
        ArquivoFirmware a = arquivo(dir, "valvula_v4_3.bin", 20_000);
        List<Double> passos = new ArrayList<>();
        var r = EnvioFirmware.enviar(URI.create("http://127.0.0.1:" + porta), a, passos::add, () -> false);
        assertTrue(r.confirmado());
        assertEquals(1.0, passos.getLast());
        assertTrue(passos.size() > 3);
        assertTrue(recebido.get().length > 20_000);
    }

    @Test
    void mostraMotivoDaRecusa(@TempDir Path dir) throws Exception {
        // O app não deixaria escolher este arquivo; aqui forçamos para ver a mensagem da válvula.
        Path f = dir.resolve("outro.bin");
        Files.write(f, new byte[]{(byte) 0xE9, 0});
        ArquivoFirmware a = new ArquivoFirmware(f, "outro.bin", 2, Files.getLastModifiedTime(f).toInstant(), List.of());
        IOException e = assertThrows(IOException.class,
                () -> EnvioFirmware.enviar(URI.create("http://127.0.0.1:" + porta), a, x -> { }, () -> false));
        assertTrue(e.getMessage().contains("Arquivo incompativel"));
    }

    @Test
    void cancela(@TempDir Path dir) throws Exception {
        ArquivoFirmware a = arquivo(dir, "valvula_v4_3.bin", 50_000);
        AtomicBoolean cancelado = new AtomicBoolean(true);
        assertThrows(IOException.class,
                () -> EnvioFirmware.enviar(URI.create("http://127.0.0.1:" + porta), a, x -> { }, cancelado::get));
    }
}
