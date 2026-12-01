package br.com.wbm.controlar.comms;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class LeitorRelatorioValvulaTest {

    @Test
    void leCiclosDoRelatorioDaValvula() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", t -> {
            assertTrue(t.getRequestURI().toString().contains("acao=baixar_logs"));
            StringBuilder sb = new StringBuilder("VALVULA ID:            5\r\nVERSAO FIRMWARE:       V4.3 (BUILD 1)\r\n"
                    + "CICLOS TOTAIS:         777 (vida util acumulada)\r\n");
            sb.append("log ".repeat(50_000));
            byte[] b = sb.toString().getBytes(StandardCharsets.UTF_8);
            t.sendResponseHeaders(200, b.length);
            try {
                t.getResponseBody().write(b);
            } catch (java.io.IOException ignorado) {
                // o leitor fecha antes do fim
            }
            t.close();
        });
        s.start();
        try {
            var info = LeitorRelatorioValvula.ler(5, URI.create("http://127.0.0.1:" + s.getAddress().getPort()),
                    Duration.ofSeconds(2)).orElseThrow();
            assertEquals(777, info.ciclos());
            assertEquals("V4.3 (BUILD 1)", info.versao());
        } finally {
            s.stop(0);
        }
    }
}
