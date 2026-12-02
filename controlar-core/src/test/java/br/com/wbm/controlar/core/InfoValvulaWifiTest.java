package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class InfoValvulaWifiTest {
    static final String RELATORIO = """
            --------------------------------------------------------------------------------\r
            VALVULA ID:            7\r
            MESTRE CONFIGURADO:    101\r
            VERSAO FIRMWARE:       V4.3 (BUILD 26112903)\r
            DATA DA COMPILACAO:    Nov 29 2026 10:00:00\r
            CICLOS TOTAIS:         12345 (vida util acumulada)\r
            \r
            CICLOS NO INICIO DA SESSAO:     12000\r
            """;

    @Test
    void leCiclosEVersao() {
        Instant t = Instant.parse("2026-12-01T17:30:00Z");
        InfoValvulaWifi i = InfoValvulaWifi.ler(7, RELATORIO, t).orElseThrow();
        assertEquals(12345, i.ciclos());
        assertEquals("V4.3 (BUILD 26112903)", i.versao());
        assertEquals(t, i.lidoEm());
        assertEquals(7, i.idNaValvula());
        assertFalse(i.idDiferente());
        assertTrue(InfoValvulaWifi.ler(3, RELATORIO, t).orElseThrow().idDiferente());
    }

    @Test
    void semLinhaDeCiclos() {
        assertTrue(InfoValvulaWifi.ler(7, "VALVULA ID: 7", Instant.now()).isEmpty());
    }

    @Test
    void gravaECarrega() {
        InfoValvulaWifi i = new InfoValvulaWifi(3, 99, "V4.3; teste", Instant.parse("2026-12-01T17:30:00Z"));
        InfoValvulaWifi c = InfoValvulaWifi.carregar(3, i.gravar()).orElseThrow();
        assertEquals(99, c.ciclos());
        assertEquals(i.lidoEm(), c.lidoEm());
        assertEquals("V4.3, teste", c.versao());
        assertTrue(InfoValvulaWifi.carregar(3, "lixo").isEmpty());
        InfoValvulaWifi comId = new InfoValvulaWifi(3, 5, "V4", Instant.parse("2026-12-01T17:30:00Z"), 9);
        assertEquals(9, InfoValvulaWifi.carregar(3, comId.gravar()).orElseThrow().idNaValvula());
        assertEquals(42, InfoValvulaWifi.carregar(3, "42;2026-12-01T17:30:00Z;V4.3").orElseThrow().ciclos());
    }
}
