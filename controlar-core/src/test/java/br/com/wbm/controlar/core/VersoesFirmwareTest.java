package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersoesFirmwareTest {

    private static int[] bloco() {
        return new int[VersoesFirmware.QUANTIDADE_REGISTRADORES];
    }

    @Test
    void juntaAammEDdrrNoBuild() {
        int[] b = bloco();
        b[0] = 29;
        b[1] = 2611;
        b[2] = 2903;
        b[11] = 2611;
        b[31] = 2903;
        VersoesFirmware v = VersoesFirmware.decodificar(Instant.EPOCH, b);
        assertEquals("V2.9", v.versaoMestreTexto());
        assertEquals(26112903L, v.valvula(1).orElseThrow().build());
        assertEquals("26.11.29.03", v.valvula(1).orElseThrow().versaoTexto());
        assertEquals(20, v.valvulas().size());
    }

    @Test
    void buildInvalidoViraSemInformacao() {
        int[] b = bloco();
        b[1] = 2611;
        b[2] = 2903;
        b[11] = 2613; // mês 13
        b[31] = 2903;
        VersoesFirmware v = VersoesFirmware.decodificar(Instant.EPOCH, b);
        assertFalse(v.valvula(1).orElseThrow().conhecido());
        assertEquals(VersoesFirmware.Status.SEM_INFORMACAO, v.status(1));
        assertEquals("--.--.--.--", v.valvula(1).orElseThrow().versaoTexto());
    }

    @Test
    void contaPorStatusSoAteAQuantidade() {
        int[] b = bloco();
        b[1] = 2611;
        b[2] = 2903;
        for (int no = 1; no <= 20; no++) {
            b[10 + no] = no == 2 ? 2610 : 2611;
            b[30 + no] = no == 2 ? 101 : 2903;
        }
        b[13] = 0; // válvula 3 sem informação
        b[33] = 0;
        VersoesFirmware v = VersoesFirmware.decodificar(Instant.EPOCH, b);
        assertEquals(2, v.contar(VersoesFirmware.Status.ATUALIZADA, 4));
        assertEquals(1, v.contar(VersoesFirmware.Status.DESATUALIZADA, 4));
        assertEquals(1, v.contar(VersoesFirmware.Status.SEM_INFORMACAO, 4));
    }

    @Test
    void semReferenciaNaoDizQueEstaDesatualizada() {
        int[] b = bloco();
        b[11] = 2611;
        b[31] = 2903;
        VersoesFirmware v = VersoesFirmware.decodificar(Instant.EPOCH, b);
        assertEquals(VersoesFirmware.Status.SEM_INFORMACAO, v.status(1));
    }

    @Test
    void naoSuportadoNaoTemValvulas() {
        VersoesFirmware v = VersoesFirmware.naoSuportado(Instant.EPOCH);
        assertFalse(v.suportado());
        assertEquals("desconhecida", v.versaoMestreTexto());
        assertEquals(VersoesFirmware.Status.SEM_INFORMACAO, v.status(1));
    }

    @Test
    void validaComoOFirmware() {
        assertTrue(VersoesFirmware.buildValido(26112903L));
        assertFalse(VersoesFirmware.buildValido(0));
        assertFalse(VersoesFirmware.buildValido(26003203L));
        assertThrows(IllegalArgumentException.class, () -> VersoesFirmware.decodificar(Instant.EPOCH, new int[10]));
    }
}
