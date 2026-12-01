package br.com.wbm.controlar.comms;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RedeWifiWindowsTest {

    @Test
    void leRedeAtualEmPortugues() {
        String saida = """
                Há 1 interface no sistema:

                    Nome                   : Wi-Fi
                    Descrição              : Intel(R) Wi-Fi 6 AX201 160MHz
                    Estado                 : conectado
                    SSID                   : VALVULA_3
                    BSSID                  : 24:6f:28:aa:bb:cc
                    Tipo de rede           : Infraestrutura
                """;
        assertEquals(Optional.of("VALVULA_3"), RedeWifiWindows.lerRedeAtual(saida));
    }

    @Test
    void semRedeQuandoDesconectado() {
        String saida = """
                    Name                   : Wi-Fi
                    State                  : disconnected
                """;
        assertEquals(Optional.empty(), RedeWifiWindows.lerRedeAtual(saida));
    }

    @Test
    void listaRedesVisiveis() {
        String saida = """
                Interface name : Wi-Fi
                There are 3 networks currently visible.

                SSID 1 : Fabrica
                    Network type            : Infrastructure
                    Authentication          : WPA2-Personal
                SSID 2 : VALVULA_12
                    Network type            : Infrastructure
                SSID 3 :
                    Network type            : Infrastructure
                """;
        assertEquals(List.of("Fabrica", "VALVULA_12"), RedeWifiWindows.lerRedes(saida));
    }

    @Test
    void perfilEscapaCaracteres() {
        String xml = RedeWifiWindows.perfilXml("VALVULA_1", "a<b&c");
        assertTrue(xml.contains("<name>VALVULA_1</name>"));
        assertTrue(xml.contains("<keyMaterial>a&lt;b&amp;c</keyMaterial>"));
    }

    @Test
    void decodificaUtf8ECp850() {
        String t = "Um perfil com esse nome já existe na política";
        assertEquals(t, RedeWifiWindows.decodificar(t.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(t, RedeWifiWindows.decodificar(t.getBytes(java.nio.charset.Charset.forName("Cp850"))));
    }
}
