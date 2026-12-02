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

    /** Rede que o mestre abre quando está em modo setup (sem dashboard de sinal). */
    public static String ssidSetup(int idMestre) {
        return "CONTROLADOR_" + idMestre;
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

    public static List<SinalValvula> ler(List<String> enderecos, int porta, Duration limite) throws IOException {
        IOException ultima = null;
        for (String ip : enderecos) {
            try {
                return ler(URI.create("http://" + ip + ":" + porta), limite);
            } catch (IOException e) {
                ultima = new IOException(ip + ": " + e.getMessage(), e);
            }
        }
        throw ultima != null ? ultima : new IOException("O PC não recebeu IP da rede do mestre.");
    }

    static List<SinalValvula> ler(URI base, Duration limite) throws IOException {
        HttpURLConnection c = (HttpURLConnection) base.resolve("/dados_ranking").toURL().openConnection(Proxy.NO_PROXY);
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
