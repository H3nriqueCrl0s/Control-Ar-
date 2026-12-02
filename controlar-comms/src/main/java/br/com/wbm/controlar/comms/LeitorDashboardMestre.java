package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.SinalValvula;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.SocketException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lê {@code /dados_ranking} do dashboard do mestre (porta 8082, modo normal) pela rede Wi-Fi
 * ControlAr_M&lt;ID&gt;. O ponto de acesso do mestre (painlessMesh) usa 10.x.y.1 e dá ao PC 10.x.y.z.
 */
public final class LeitorDashboardMestre {
    public static final int PORTA = 8082;

    private LeitorDashboardMestre() {
    }

    public static String ssid(int idMestre) {
        return "ControlAr_M" + idMestre;
    }

    /** Rede que o mestre abre quando está em modo setup (página na porta 80, 192.168.4.1). */
    public static String ssidSetup(int idMestre) {
        return "CONTROLADOR_" + idMestre;
    }

    /** Linha do cabeçalho do TXT do mestre: "MESTRE: ID 120 | MODO: 1 | FW: V3.1 LoRa&Mesh (11/09/2026) | UPTIME: ...". */
    private static final java.util.regex.Pattern FW =
            java.util.regex.Pattern.compile("FW:[ \\t]*([^|\\r\\n]*?)[ \\t]*(?:\\|[^\\r\\n]*)?$", java.util.regex.Pattern.MULTILINE);

    /** Versão do firmware do mestre no cabeçalho do TXT de registradores ("V3.1 LoRa&Mesh (11/09/2026)"). */
    public static java.util.Optional<String> versaoNoCabecalho(String texto) {
        var m = FW.matcher(texto);
        if (!m.find()) {
            return java.util.Optional.empty();
        }
        String v = m.group(1).strip();
        return v.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(v);
    }

    /**
     * Lê só o começo do TXT de registradores do mestre (modo normal: porta 8082 /exportar_reg_leitura;
     * modo setup: porta 80 ?acao=exportar_reg_leitura) e devolve a versão do firmware dele.
     */
    public static java.util.Optional<String> lerVersao(List<String> enderecos, boolean modoSetup, Duration limite) {
        int porta = modoSetup ? PORTA_SETUP : PORTA;
        String caminho = modoSetup ? "/?acao=exportar_reg_leitura" : "/exportar_reg_leitura";
        for (String ip : enderecos) {
            try {
                HttpURLConnection c = (HttpURLConnection) URI.create("http://" + ip + ":" + porta).resolve(caminho)
                        .toURL().openConnection(Proxy.NO_PROXY);
                c.setConnectTimeout((int) limite.toMillis());
                c.setReadTimeout((int) Math.max(limite.toMillis(), 8000));
                try {
                    if (c.getResponseCode() != 200) {
                        continue;
                    }
                    try (var r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                        String linha;
                        for (int n = 0; n < 15 && (linha = r.readLine()) != null; n++) {
                            var v = versaoNoCabecalho(linha);
                            if (v.isPresent()) {
                                return v;
                            }
                        }
                    }
                } finally {
                    c.disconnect();
                }
            } catch (IOException | RuntimeException e) {
                // tenta o próximo endereço
            }
        }
        return java.util.Optional.empty();
    }

    /** Endereços 10.x.y.1 candidatos a partir dos IPs 10.x.y.z que o PC tem. */
    public static List<String> candidatos() {
        List<String> c = new ArrayList<>();
        try {
            for (NetworkInterface i : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress a : Collections.list(i.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.getHostAddress().startsWith("10.")) {
                        String ip = a.getHostAddress();
                        String gw = ip.substring(0, ip.lastIndexOf('.')) + ".1";
                        if (!gw.equals(ip) && !c.contains(gw)) {
                            c.add(gw);
                        }
                    }
                }
            }
        } catch (SocketException e) {
            // sem interfaces
        }
        return c;
    }

    /** Porta e caminho do ranking quando o mestre está em modo setup. */
    public static final int PORTA_SETUP = 80;
    static final String CAMINHO_NORMAL = "/dados_ranking";
    static final String CAMINHO_SETUP = "/?acao=dados_ranking";

    public static List<SinalValvula> ler(List<String> enderecos, int porta, Duration limite) throws IOException {
        return ler(enderecos, porta, CAMINHO_NORMAL, limite);
    }

    /** Lê o ranking na página do modo setup (rede CONTROLADOR_&lt;id&gt;). */
    public static List<SinalValvula> lerSetup(List<String> enderecos, Duration limite) throws IOException {
        return ler(enderecos, PORTA_SETUP, CAMINHO_SETUP, limite);
    }

    static List<SinalValvula> ler(List<String> enderecos, int porta, String caminho, Duration limite) throws IOException {
        IOException ultima = null;
        for (String ip : enderecos) {
            try {
                return ler(URI.create("http://" + ip + ":" + porta), caminho, limite);
            } catch (IOException e) {
                ultima = new IOException(ip + ": " + e.getMessage(), e);
            }
        }
        throw ultima != null ? ultima : new IOException("O PC não recebeu IP da rede do mestre.");
    }

    static List<SinalValvula> ler(URI base, Duration limite) throws IOException {
        return ler(base, CAMINHO_NORMAL, limite);
    }

    static List<SinalValvula> ler(URI base, String caminho, Duration limite) throws IOException {
        HttpURLConnection c = (HttpURLConnection) base.resolve(caminho).toURL().openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout((int) limite.toMillis());
        c.setReadTimeout((int) Math.max(limite.toMillis(), 8000));
        try {
            int codigo = c.getResponseCode();
            if (codigo == 403) {
                throw new IOException("o mestre não está no modo normal (o dashboard só responde no modo normal)");
            }
            if (codigo != 200) {
                throw new IOException("HTTP " + codigo);
            }
            try (InputStream in = c.getInputStream()) {
                return SinalValvula.lerJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), Instant.now());
            }
        } finally {
            c.disconnect();
        }
    }
}
