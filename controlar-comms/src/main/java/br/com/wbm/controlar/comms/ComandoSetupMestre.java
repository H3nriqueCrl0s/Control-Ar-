package br.com.wbm.controlar.comms;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Botões "ENVIAR MODO SETUP" / "RETIRAR MODO SETUP" da página web do mestre (só existe com o mestre em
 * modo setup, rede CONTROLADOR_&lt;id&gt;, porta 80). O mestre manda o comando para todas as válvulas cadastradas.
 */
public final class ComandoSetupMestre {
    public static final int PORTA = 80;
    static final String MARCA_ATIVO = "RETIRAR MODO SETUP";
    static final String MARCA_INATIVO = "ENVIAR MODO SETUP";

    private ComandoSetupMestre() {
    }

    /**
     * Envia o comando e confere na tela de registradores se o mestre ficou com o modo setup das válvulas
     * ativo. Devolve o estado lido (vazio se a página não mostrou o botão).
     */
    public static Optional<Boolean> enviar(boolean ativar, List<String> enderecos, Duration limite) throws IOException {
        return enviar(ativar, enderecos, PORTA, limite);
    }

    static Optional<Boolean> enviar(boolean ativar, List<String> enderecos, int porta, Duration limite) throws IOException {
        IOException ultima = null;
        for (String ip : enderecos) {
            URI base = URI.create("http://" + ip + ":" + porta);
            try {
                get(base, ativar ? "/?acao=setup" : "/?acao=retirarSetup", limite);
            } catch (IOException e) {
                ultima = new IOException(ip + ": " + e.getMessage(), e);
                continue;
            }
            return conferir(base, limite);
        }
        throw ultima != null ? ultima : new IOException("O PC não recebeu IP da rede do mestre.");
    }

    static Optional<Boolean> conferir(URI base, Duration limite) {
        try {
            get(base, "/?acao=simular", limite);
            String pagina = get(base, "/?acao=registradores", limite);
            get(base, "/?acao=menu", limite);
            return estado(pagina);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    static Optional<Boolean> estado(String pagina) {
        if (pagina.contains(MARCA_ATIVO)) {
            return Optional.of(true);
        }
        if (pagina.contains(MARCA_INATIVO)) {
            return Optional.of(false);
        }
        return Optional.empty();
    }

    static String get(URI base, String caminho, Duration limite) throws IOException {
        HttpURLConnection c = (HttpURLConnection) base.resolve(caminho).toURL().openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout((int) limite.toMillis());
        c.setReadTimeout((int) Math.max(limite.toMillis(), 8000));
        try {
            int codigo = c.getResponseCode();
            if (codigo != 200) {
                throw new IOException("HTTP " + codigo);
            }
            try (InputStream in = c.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
