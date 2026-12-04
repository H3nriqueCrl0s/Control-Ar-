package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.Paridade;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.VersoesFirmware;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Leitura das versões de firmware (30300 a 30370) contra o mestre falso. */
class FonteModbusRtuFirmwareTest {
    private final MapaRegistradores mapa = MapaRegistradores.padrao();
    private final ConfiguracaoSerial cfg = new ConfiguracaoSerial("COM9", 19200, 8, Paridade.NENHUMA, 1, 101,
            200, 3, 1000, FuncaoLeitura.FC04);
    private EscravoModbusFalso mestre;
    private FonteModbusRtu fonte;

    @BeforeEach
    void preparar() throws FalhaComunicacao {
        mestre = new EscravoModbusFalso(101);
        fonte = new FonteModbusRtu(cfg, mapa, c -> mestre, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        fonte.conectar();
    }

    @Test
    void leOBlocoDeFirmwareNumaRequisicao() throws FalhaComunicacao {
        int base = 30300 - 30001; // endereço 299
        mestre.registradores.put(base, 31);
        mestre.registradores.put(base + 1, 2611);
        mestre.registradores.put(base + 2, 2903);
        mestre.registradores.put(base + 11, 2611); // válvula 1
        mestre.registradores.put(base + 31, 2903);
        mestre.registradores.put(base + 51, 4);
        mestre.registradores.put(base + 12, 2610); // válvula 2, antiga
        mestre.registradores.put(base + 32, 1501);
        mestre.registradores.put(base + 52, 30);
        mestre.registradores.put(base + 53, 65535); // válvula 3 nunca anunciou
        int antes = mestre.requisicoes.size();

        VersoesFirmware v = fonte.lerFirmware();

        assertEquals(1, mestre.requisicoes.size() - antes);
        byte[] q = mestre.requisicoes.get(mestre.requisicoes.size() - 1);
        assertEquals(4, q[1] & 0xFF);
        assertEquals(299, ((q[2] & 0xFF) << 8) | (q[3] & 0xFF));
        assertEquals(71, ((q[4] & 0xFF) << 8) | (q[5] & 0xFF));
        assertTrue(v.suportado());
        assertEquals("V3.1", v.versaoMestreTexto());
        assertEquals(26112903L, v.buildMaisRecente());
        assertEquals(VersoesFirmware.Status.ATUALIZADA, v.status(1));
        assertEquals(VersoesFirmware.Status.DESATUALIZADA, v.status(2));
        assertEquals(VersoesFirmware.Status.SEM_INFORMACAO, v.status(3));
        assertEquals("26.10.15.01", v.valvula(2).orElseThrow().versaoTexto());
        assertEquals(4, v.valvula(1).orElseThrow().minutos().orElseThrow());
        assertTrue(v.valvula(3).orElseThrow().minutos().isEmpty());
    }

    @Test
    void firmwareAntigoSemOsRegistradoresViraNaoSuportado() throws FalhaComunicacao {
        mestre.defeitoPor(EscravoModbusFalso.Defeito.EXCECAO_ENDERECO, 1);
        VersoesFirmware v = fonte.lerFirmware();
        assertFalse(v.suportado());
    }

    @Test
    void timeoutContinuaSendoFalha() {
        mestre.defeitoPor(EscravoModbusFalso.Defeito.MUDO, 3);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> fonte.lerFirmware());
        assertEquals(ResultadoLeitura.TIMEOUT, f.tipo());
    }
}
