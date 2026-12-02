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

    @Test
    void listaVazia() {
        assertTrue(SinalValvula.lerJson("[]", Instant.now()).isEmpty());
    }
}
