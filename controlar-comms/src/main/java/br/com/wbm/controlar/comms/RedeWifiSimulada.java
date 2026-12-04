package br.com.wbm.controlar.comms;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** Wi-Fi de mentira para desenvolver e demonstrar sem válvula: vê VALVULA_1 a VALVULA_20. */
public final class RedeWifiSimulada implements RedeWifi {
    private volatile String atual = "WIFI_FABRICA";

    @Override
    public Optional<String> redeAtual() {
        return Optional.ofNullable(atual);
    }

    @Override
    public List<String> redesVisiveis() {
        return java.util.stream.Stream.concat(IntStream.rangeClosed(1, 20).mapToObj(n -> "VALVULA_" + n),
                java.util.stream.Stream.of("ControlAr_M101", "ControlAr_M201", "CONTROLADOR_120")).toList();
    }

    @Override
    public void conectar(String ssid, String senha, Duration limite) throws InterruptedException {
        Thread.sleep(800);
        atual = ssid;
    }

    @Override
    public void voltarPara(Optional<String> ssid) {
        atual = ssid.orElse(null);
    }

    @Override
    public void esquecer(String ssid) {
    }
}
