package br.com.wbm.controlar.comms;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** Válvula falsa que imita o servidor_web.ino: lê só a primeira linha e, no modomesh, "reinicia". */
class SaidaSetupValvulaTest {
    enum Modo { REINICIA_COM_TEXTO, REINICIA_SEM_TEXTO, MOTOR_MOVENDO, NAO_E_VALVULA }

    ServerSocket servidor;
    final List<String> pedidos = new CopyOnWriteArrayList<>();

    static final String CABECALHO = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\n\r\n<html><body>";
    static final String RODAPE = "</body>\n</html>";
    static final String CONFIRMA = "<div class='card-header'>⚡ INICIAR MODO OPERAÇÃO</div>"
            + "<a href='?acao=modomesh'>SIM, INICIAR VÁLVULA</a>";

    int subir(Modo modo) throws IOException {
        servidor = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!servidor.isClosed()) {
                try (Socket s = servidor.accept()) {
                    String linha = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8)).readLine();
                    pedidos.add(linha.split(" ")[1]);
                    OutputStream o = s.getOutputStream();
                    if (linha.contains("acao=sair")) {
                        o.write((CABECALHO + (modo == Modo.NAO_E_VALVULA ? "outra coisa" : CONFIRMA) + RODAPE).getBytes(StandardCharsets.UTF_8));
                    } else if (linha.contains("acao=modomesh")) {
                        if (modo == Modo.MOTOR_MOVENDO) {
                            o.write((CABECALHO + CONFIRMA + RODAPE).getBytes(StandardCharsets.UTF_8));
                        } else if (modo == Modo.REINICIA_COM_TEXTO) {
                            o.write((CABECALHO + "🔄 REINICIALIZANDO SISTEMA...").getBytes(StandardCharsets.UTF_8));
                            s.setSoLinger(true, 0); // esp_restart(): a conexão cai sem fechar direito
                        } else {
                            s.setSoLinger(true, 0);
                        }
                    }
                } catch (IOException e) {
                    return;
                }
            }
        });
        return servidor.getLocalPort();
    }

    @AfterEach
    void descer() throws IOException {
        if (servidor != null) servidor.close();
    }

    SaidaSetupValvula.Resultado sair(int porta) throws IOException {
        return SaidaSetupValvula.sair(List.of("127.0.0.1"), porta, Duration.ofSeconds(2));
    }

    @Test
    void sairEConfirmarComoNoCelular() throws Exception {
        assertEquals(SaidaSetupValvula.Resultado.REINICIANDO, sair(subir(Modo.REINICIA_COM_TEXTO)));
        assertEquals(List.of("/?acao=sair", "/?acao=modomesh"), pedidos);
    }

    @Test
    void conexaoQueCaiSemTextoContaComoReinicio() throws Exception {
        assertEquals(SaidaSetupValvula.Resultado.CONEXAO_CAIU, sair(subir(Modo.REINICIA_SEM_TEXTO)));
    }

    @Test
    void motorSeMovendoRecusa() throws Exception {
        assertEquals(SaidaSetupValvula.Resultado.MOTOR_EM_MOVIMENTO, sair(subir(Modo.MOTOR_MOVENDO)));
    }

    @Test
    void paginaQueNaoEDaValvulaNaoMandaOComando() throws Exception {
        int porta = subir(Modo.NAO_E_VALVULA);
        assertThrows(IOException.class, () -> sair(porta));
        assertEquals(List.of("/?acao=sair"), pedidos);
    }

    @Test
    void semValvulaNaRedeDaErro() throws Exception {
        int porta;
        try (ServerSocket livre = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            porta = livre.getLocalPort();
        }
        assertThrows(IOException.class, () -> sair(porta));
    }
}
