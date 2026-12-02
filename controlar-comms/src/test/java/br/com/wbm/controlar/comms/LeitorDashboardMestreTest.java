package br.com.wbm.controlar.comms;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class LeitorDashboardMestreTest {
    @Test
    void leVersaoNoCabecalhoDoTxt() {
        String t = "=====\r\n   REGISTRADORES DE LEITURA (INPUT)\r\n=====\r\n"
                + "MESTRE: ID 120 | MODO: 1 | FW: V3.1 LoRa&Mesh (11/09/2026) | UPTIME: 0d 01h 02m 03s\r\n";
        assertEquals(Optional.of("V3.1 LoRa&Mesh (11/09/2026)"), LeitorDashboardMestre.versaoNoCabecalho(t));
    }

    @Test
    void semCabecalhoNaoInventaVersao() {
        assertEquals(Optional.empty(), LeitorDashboardMestre.versaoNoCabecalho("<html>login</html>"));
    }
}
