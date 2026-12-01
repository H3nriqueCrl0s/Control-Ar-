package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class ArquivoFirmwareTest {

    @Test
    void aceitaBinDeValvula(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("valvula_v4_3.bin");
        Files.write(f, new byte[]{(byte) 0xE9, 1, 2, 3});
        ArquivoFirmware a = ArquivoFirmware.ler(f);
        assertTrue(a.valido(), a.problemas().toString());
        assertEquals(4, a.tamanho());
    }

    @Test
    void recusaNomeErrado() {
        var p = ArquivoFirmware.conferir("firmware.bin", 1000, 0xE9);
        assertEquals(1, p.size());
        assertTrue(p.getFirst().contains("valvula_"));
    }

    @Test
    void recusaExtensaoVazioEImagemNaoEsp32() {
        assertEquals(1, ArquivoFirmware.conferir("valvula_x.hex", 10, 0xE9).size());
        assertTrue(ArquivoFirmware.conferir("valvula_x.bin", 0, -1).getFirst().contains("vazio"));
        assertTrue(ArquivoFirmware.conferir("valvula_x.bin", 10, 0x00).getFirst().contains("ESP32"));
        assertTrue(ArquivoFirmware.conferir("valvula_x.bin", ArquivoFirmware.TAMANHO_MAXIMO + 1, 0xE9).getFirst().contains("grande"));
    }

    @Test
    void historicoCriaCabecalhoEAcrescenta(@TempDir Path dir) throws Exception {
        LocalDateTime t = LocalDateTime.of(2026, 12, 1, 8, 30, 5);
        HistoricoFirmware.registrar(dir, HistoricoFirmware.linha(t, 3, "valvula_v4_3.bin", 1_200_000, true, null));
        Path f = HistoricoFirmware.registrar(dir, HistoricoFirmware.linha(t, 12, "valvula_v4_3.bin", 1_200_000, false, "rede não apareceu"));
        String txt = Files.readString(f);
        assertEquals(1, txt.split("ATUALIZAÇÕES DE FIRMWARE", -1).length - 1);
        assertTrue(txt.contains("01/12/2026 08:30:05 |      03 | valvula_v4_3.bin"));
        assertTrue(txt.contains("| OK"));
        assertTrue(txt.contains("FALHOU: rede não apareceu"));
    }
}
