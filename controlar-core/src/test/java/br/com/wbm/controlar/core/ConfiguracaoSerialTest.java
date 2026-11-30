package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConfiguracaoSerialTest {
    @Test
    void padraoDoMestre() {
        ConfiguracaoSerial c = ConfiguracaoSerial.padrao("COM4").comDeviceId(101);
        assertEquals("8N1", c.formato());
        assertEquals("COM4 19200 8N1, ID 101, funcao 04, timeout 1000 ms, 3 tentativas", c.descricao());
    }

    @Test
    void recusaValoresForaDaFaixa() {
        ConfiguracaoSerial c = ConfiguracaoSerial.padrao("COM4");
        assertThrows(IllegalArgumentException.class, () -> c.comDeviceId(0));
        assertThrows(IllegalArgumentException.class, () -> c.comDeviceId(248));
        assertThrows(IllegalArgumentException.class, () -> c.comBaudRate(4800));
        assertThrows(IllegalArgumentException.class, () -> c.comPorta(" "));
    }
}
