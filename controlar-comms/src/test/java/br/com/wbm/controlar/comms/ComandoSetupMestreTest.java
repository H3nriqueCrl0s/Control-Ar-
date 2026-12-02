package br.com.wbm.controlar.comms;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ComandoSetupMestreTest {
    HttpServer servidor;
    final List<String> pedidos = new ArrayList<>();
    boolean setupAtivo;

    @BeforeEach
    void subir() throws Exception {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/", t -> {
            String q = t.getRequestURI().getQuery();
            pedidos.add(q);
            if ("acao=setup".equals(q)) setupAtivo = true;
            if ("acao=retirarSetup".equals(q)) setupAtivo = false;
            String corpo = "<html>" + ("acao=registradores".equals(q)
                    ? (setupAtivo ? "<a href='?acao=retirarSetup'>RETIRAR MODO SETUP</a>" : "<a href='?acao=setup'>ENVIAR MODO SETUP</a>")
                    : "menu") + "</html>";
            byte[] b = corpo.getBytes(StandardCharsets.UTF_8);
            t.sendResponseHeaders(200, b.length);
            try (OutputStream o = t.getResponseBody()) { o.write(b); }
        });
        servidor.start();
    }

    @AfterEach
    void descer() {
        servidor.stop(0);
    }

    int porta() {
        return servidor.getAddress().getPort();
    }

    @Test
    void enviaEConfereQueFicouAtivo() throws Exception {
        var r = ComandoSetupMestre.enviar(true, List.of("127.0.0.1"), porta(), Duration.ofSeconds(2));
        assertEquals(Optional.of(true), r);
        assertEquals(List.of("acao=setup", "acao=simular", "acao=registradores", "acao=menu"), pedidos);
    }

    @Test
    void retiraEConfere() throws Exception {
        setupAtivo = true;
        assertEquals(Optional.of(false), ComandoSetupMestre.enviar(false, List.of("127.0.0.1"), porta(), Duration.ofSeconds(2)));
        assertEquals("acao=retirarSetup", pedidos.getFirst());
    }

    @Test
    void estadoDesconhecidoSemBotao() {
        assertEquals(Optional.empty(), ComandoSetupMestre.estado("<html>outra tela</html>"));
    }
}
