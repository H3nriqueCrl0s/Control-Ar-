package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SinalValvulaTest {
    static final String JSON = "[{\"pos\":1,\"ranking\":1,\"id\":3,\"score\":88.0,\"rssi\":-92.4,\"snr\":7.2,\"qGeral\":86.5,"
            + "\"qTxtGeral\":\"MUITO BOA\",\"qTxtDireta\":\"BOA\",\"tconf\":\"--\",\"maturidade\":\"consolidado\",\"rsRx\":-1},"
            + "{\"pos\":0,\"ranking\":0,\"id\":7,\"score\":-2.0,\"rssi\":0.0,\"snr\":0.0,\"qGeral\":0.0,"
            + "\"qTxtGeral\":\"----\",\"maturidade\":\"offline\"},"
            + "{\"id\":12,\"rssi\":-118.0,\"snr\":-9.5,\"qGeral\":41.0,\"qTxtGeral\":\"RUIM\",\"maturidade\":\"preliminar\"},"
            + "{\"id\":14,\"rssi\":-105.0,\"snr\":1.0,\"qGeral\":70.0,\"qTxtGeral\":\"RAZOAVEL\",\"maturidade\":\"consolidado\"}]";

    @Test
    void leDashboard() {
        List<SinalValvula> l = SinalValvula.lerJson(JSON, Instant.now());
        assertEquals(4, l.size());
        SinalValvula v3 = l.getFirst();
        assertEquals(3, v3.id());
        assertEquals(-92.4, v3.rssi(), 0.01);
        assertEquals(SinalValvula.Nivel.BOM, v3.nivel());
        assertEquals("MUITO BOA · -92 dBm · SNR 7", v3.resumo());
        assertEquals(SinalValvula.Nivel.SEM_DADO, l.get(1).nivel());
        assertEquals("sem comunicação", l.get(1).resumo());
        assertEquals(SinalValvula.Nivel.RUIM, l.get(2).nivel());
        assertEquals(SinalValvula.Nivel.MEDIO, l.get(3).nivel());
        assertTrue(l.get(3).resumo().startsWith("RAZOÁVEL"));
    }

    /** Mestre mesh com válvula mesh: sem RSSI/SNR (só existem no LoRa), rede vem de cLora/cMesh. */
    @Test
    void valvulaMesh() {
        String json = "[{\"id\":1,\"rssi\":0.0,\"snr\":0.0,\"qGeral\":91.0,\"qTxtGeral\":\"MUITO BOA\","
                + "\"maturidade\":\"consolidado\",\"cLora\":0,\"cMesh\":42,\"remReal\":0},"
                + "{\"id\":2,\"rssi\":-95.0,\"snr\":6.0,\"qGeral\":80.0,\"qTxtGeral\":\"BOA\","
                + "\"maturidade\":\"consolidado\",\"cLora\":10,\"cMesh\":5,\"remReal\":2},"
                + "{\"id\":3,\"rssi\":-110.0,\"snr\":-3.0,\"qGeral\":60.0,\"qTxtGeral\":\"RAZOAVEL\","
                + "\"maturidade\":\"consolidado\",\"cLora\":8,\"cMesh\":0,\"remReal\":5}]";
        List<SinalValvula> l = SinalValvula.lerJson(json, Instant.now());
        assertEquals("Mesh", l.get(0).rede());
        assertTrue(l.get(0).viaMesh());
        assertEquals("MUITO BOA · via Mesh", l.get(0).resumo());
        assertEquals(SinalValvula.Nivel.BOM, l.get(0).nivel());
        assertEquals("LoRa+Mesh", l.get(1).rede());
        assertEquals("BOA · -95 dBm · SNR 6 · via LoRa+Mesh", l.get(1).resumo());
        assertEquals("LoRa(R05)", l.get(2).rede());
        assertFalse(l.get(2).viaMesh());
        // JSON antigo, sem os contadores: sem rede, texto igual ao de antes
        assertEquals("", SinalValvula.lerJson(JSON, Instant.now()).getFirst().rede());
    }

    @Test
    void listaVazia() {
        assertTrue(SinalValvula.lerJson("[]", Instant.now()).isEmpty());
    }
}
