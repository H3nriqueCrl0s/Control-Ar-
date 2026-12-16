package br.com.wbm.controlar.comms;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * Tira a válvula do modo setup pela página web dela (rede VALVULA_n, porta 80), fazendo o mesmo que o
 * operador faz no celular: menu "Sair" ({@code ?acao=sair}) e depois "SIM, INICIAR VÁLVULA"
 * ({@code ?acao=modomesh}). O firmware (servidor_web.ino, valvula_v3_4) grava funcao = 0 e reinicia em
 * modo operação. Ele recusa se o motor estiver se movendo (estado != 0).
 */
public final class SaidaSetupValvula {
    public static final int PORTA = 80;
    static final String MARCA_CONFIRMACAO = "INICIAR MODO OPERA";
    static final String MARCA_REINICIANDO = "REINICIALIZANDO";

    public enum Resultado {
        /** A válvula respondeu "REINICIALIZANDO SISTEMA". */
        REINICIANDO,
        /** A conexão caiu logo depois do comando (a válvula reinicia sem fechar a conexão). */
        CONEXAO_CAIU,
        /** A válvula mostrou de novo a confirmação: o motor estava se movendo. */
        MOTOR_EM_MOVIMENTO
    }

    private SaidaSetupValvula() {
    }

    public static Resultado sair(List<String> enderecos, Duration limite) throws IOException {
        return sair(enderecos, PORTA, limite);
    }

    static Resultado sair(List<String> enderecos, int porta, Duration limite) throws IOException {
        IOException ultima = null;
        for (String ip : enderecos) {
            String primeira;
            try {
                primeira = get(ip, porta, "/?acao=sair", limite).texto();
            } catch (IOException e) {
                ultima = new IOException(ip + ": " + e.getMessage(), e);
                continue;
            }
            if (!primeira.contains(MARCA_CONFIRMACAO)) {
                throw new IOException(ip + " respondeu, mas não mostrou a tela \"Iniciar modo operação\". "
                        + "Essa página é mesmo de uma válvula em modo setup?");
            }
            Resposta r = get(ip, porta, "/?acao=modomesh", limite);
            return avaliar(r);
        }
        throw ultima != null ? ultima : new IOException("O PC não recebeu IP da rede da válvula.");
    }

    static Resultado avaliar(Resposta r) throws IOException {
        if (r.texto().contains(MARCA_REINICIANDO)) {
            return Resultado.REINICIANDO;
        }
        if (r.texto().contains(MARCA_CONFIRMACAO)) {
            return Resultado.MOTOR_EM_MOVIMENTO;
        }
        if (r.caiu() || !r.texto().contains("</html>")) {
            // A página completa termina em </html>; sem ela, a válvula reiniciou no meio da resposta.
            return Resultado.CONEXAO_CAIU;
        }
        throw new IOException("A válvula respondeu ao comando de sair do setup com uma página inesperada.");
    }

    record Resposta(String texto, boolean caiu) {
    }

    /**
     * GET bem simples por socket: a válvula reinicia no meio da resposta sem fechar a conexão, e assim dá
     * para guardar o que chegou antes da queda. Falha de conexão (antes de mandar o pedido) vira exceção.
     */
    static Resposta get(String ip, int porta, String caminho, Duration limite) throws IOException {
        try (Socket s = new Socket(Proxy.NO_PROXY)) {
            s.connect(new InetSocketAddress(ip, porta), (int) limite.toMillis());
            s.setSoTimeout((int) Math.max(limite.toMillis(), 8000));
            OutputStream out = s.getOutputStream();
            out.write(("GET " + caminho + " HTTP/1.1\r\nHost: " + ip + "\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.flush();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            boolean caiu = false;
            try {
                InputStream in = s.getInputStream();
                byte[] b = new byte[2048];
                int n;
                while ((n = in.read(b)) > 0) {
                    buf.write(b, 0, n);
                }
            } catch (SocketTimeoutException e) {
                caiu = true;
            } catch (IOException e) {
                caiu = true; // conexão resetada pela válvula ao reiniciar
            }
            return new Resposta(buf.toString(StandardCharsets.UTF_8), caiu);
        }
    }
}
