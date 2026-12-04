package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.InfoValvulaWifi;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Baixa o relatório de logs da válvula em modo setup ({@code GET /?acao=baixar_logs}, porta 80) e tira
 * dele os ciclos e a versão. Para de ler assim que acha a linha de ciclos (o resto é o log, que é longo).
 */
public final class LeitorRelatorioValvula {
    public static final int PORTA = 80;
    private static final int LIMITE_BYTES = 512 * 1024;

    private LeitorRelatorioValvula() {
    }

    public static Optional<InfoValvulaWifi> ler(int valvula, List<String> enderecos, int porta, Duration limite)
            throws IOException {
        IOException ultima = null;
        for (String ip : enderecos) {
            try {
                return ler(valvula, URI.create("http://" + ip + ":" + porta), limite);
            } catch (IOException e) {
                ultima = e;
            }
        }
        throw ultima != null ? ultima : new IOException("Nenhum endereço para tentar.");
    }

    static Optional<InfoValvulaWifi> ler(int valvula, URI base, Duration limite) throws IOException {
        HttpURLConnection c = (HttpURLConnection) base.resolve("/?acao=baixar_logs").toURL().openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout((int) limite.toMillis());
        c.setReadTimeout((int) Math.max(limite.toMillis(), 8000));
        try {
            int codigo = c.getResponseCode();
            if (codigo != 200) {
                throw new IOException(base.getHost() + ": HTTP " + codigo);
            }
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[2048];
                int n;
                while ((n = in.read(b)) > 0 && buf.size() < LIMITE_BYTES) {
                    buf.write(b, 0, n);
                    String parcial = buf.toString(StandardCharsets.UTF_8);
                    int i = parcial.indexOf("CICLOS TOTAIS:");
                    if (i >= 0 && parcial.indexOf('\n', i) > 0) {
                        break;
                    }
                }
            }
            return InfoValvulaWifi.ler(valvula, buf.toString(StandardCharsets.UTF_8), Instant.now());
        } finally {
            c.disconnect();
        }
    }
}
