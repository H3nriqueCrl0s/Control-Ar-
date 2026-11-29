package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapaRegistradoresTest {
    @Test
    void mapaPadraoDoFirmwareRev24() {
        MapaRegistradores m = MapaRegistradores.padrao();
        assertEquals(30001, m.baseErro());
        assertEquals(30021, m.basePosicao());
        assertEquals(30041, m.baseTemperatura());
        assertEquals(30200, m.baseSetpoint());
        assertEquals(20, m.valvulasMaximo());
        assertEquals(0, m.endereco(30001));
        assertEquals(199, m.endereco(30200));
        assertTrue(m.temperaturaComSinal());
    }

    @Test
    void recusaRegistradoresDeEscrita() {
        Properties p = propriedades();
        p.setProperty("registrador.setpoint.base", "40001");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> MapaRegistradores.de(p));
        assertTrue(e.getMessage().contains("leitura"));
    }

    @Test
    void recusaBlocoQuePassaDe39999() {
        Properties p = propriedades();
        p.setProperty("registrador.erro.base", "39990");
        assertThrows(IllegalArgumentException.class, () -> MapaRegistradores.de(p));
    }

    @Test
    void avisaChaveFaltando() {
        Properties p = propriedades();
        p.remove("registrador.posicao.base");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> MapaRegistradores.de(p));
        assertTrue(e.getMessage().contains("registrador.posicao.base"));
    }

    private static Properties propriedades() {
        Properties p = new Properties();
        p.setProperty("registrador.erro.base", "30001");
        p.setProperty("registrador.posicao.base", "30021");
        p.setProperty("registrador.temperatura.base", "30041");
        p.setProperty("registrador.setpoint.base", "30200");
        p.setProperty("valvulas.maximo", "20");
        p.setProperty("endereco.referencia", "30001");
        return p;
    }
}
