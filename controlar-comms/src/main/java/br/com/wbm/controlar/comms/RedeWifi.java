package br.com.wbm.controlar.comms;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Wi-Fi do PC, usado para entrar na rede da válvula em modo setup e voltar para a rede de antes. */
public interface RedeWifi {

    /** Rede em que o PC está agora, se estiver em alguma. */
    Optional<String> redeAtual() throws IOException;

    /** Redes que o PC está vendo. */
    List<String> redesVisiveis() throws IOException;

    /** Conecta na rede e espera até {@code limite} o PC aparecer conectado nela. */
    void conectar(String ssid, String senha, Duration limite) throws IOException, InterruptedException;

    /** Volta para a rede de antes; vazia = só desconecta. */
    void voltarPara(Optional<String> ssid) throws IOException;

    /** Apaga o perfil que o app criou para a rede da válvula. */
    void esquecer(String ssid);

    static RedeWifi doSistema() {
        String so = System.getProperty("os.name", "").toLowerCase();
        if (Boolean.getBoolean("controlar.firmware.simulado") || !so.contains("win")) {
            return new RedeWifiSimulada();
        }
        return new RedeWifiWindows();
    }
}
