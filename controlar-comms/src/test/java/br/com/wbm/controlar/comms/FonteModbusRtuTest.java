package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.Paridade;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.Varredura;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pilha completa (fonte, cliente, quadro) contra o mestre falso. */
class FonteModbusRtuTest {
    private final MapaRegistradores mapa = MapaRegistradores.padrao();
    private final ConfiguracaoSerial cfg = new ConfiguracaoSerial("COM9", 19200, 8, Paridade.NENHUMA, 1, 101,
            200, 3, 1000, FuncaoLeitura.FC04);
    private EscravoModbusFalso mestre;
    private FonteModbusRtu fonte;

    @BeforeEach
    void preparar() {
        mestre = new EscravoModbusFalso(101);
        // Válvula 1: erro 0, posição 50, 31 °C, setpoint 50. Válvula 2: sem comunicação, -3 °C, standby.
        mestre.registradores.put(0, 0);
        mestre.registradores.put(1, 7);
        mestre.registradores.put(20, 50);
        mestre.registradores.put(21, 0);
        mestre.registradores.put(40, 31);
        mestre.registradores.put(41, 0xFFFD);
        mestre.registradores.put(199, 50);
        mestre.registradores.put(200, 150);
        fonte = new FonteModbusRtu(cfg, mapa, c -> mestre, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    }

    @Test
    void leAsValvulasDoMapa() throws FalhaComunicacao {
        fonte.conectar();
        Varredura v = fonte.lerVarredura(2);
        assertTrue(v.sucesso());
        assertEquals(new LeituraValvula(1, 50, 50, 0, 31), v.leituras().get(0));
        assertEquals(new LeituraValvula(2, 150, 0, 7, -3), v.leituras().get(1));
    }

    @Test
    void nuncaEnviaFuncaoDeEscrita() throws FalhaComunicacao {
        fonte.conectar();
        fonte.lerVarredura(20);
        mestre.defeitoPor(EscravoModbusFalso.Defeito.MUDO, 3);
        assertThrows(FalhaComunicacao.class, () -> fonte.lerVarredura(20));
        assertFalse(mestre.requisicoes.isEmpty());
        for (byte[] q : mestre.requisicoes) {
            int f = q[1] & 0xFF;
            assertTrue(f == 3 || f == 4, "função " + f + " enviada");
        }
    }

    @Test
    void timeoutDepoisDeTodasAsTentativas() throws FalhaComunicacao {
        fonte.conectar();
        int antes = mestre.requisicoes.size();
        mestre.defeitoPor(EscravoModbusFalso.Defeito.MUDO, 3);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> fonte.lerVarredura(1));
        assertEquals(ResultadoLeitura.TIMEOUT, f.tipo());
        assertEquals(3, mestre.requisicoes.size() - antes);
    }

    @Test
    void recuperaDeUmCrcErrado() throws FalhaComunicacao {
        fonte.conectar();
        mestre.defeitoPor(EscravoModbusFalso.Defeito.CRC_ERRADO, 1);
        assertTrue(fonte.lerVarredura(2).sucesso());
    }

    @Test
    void excecaoModbusNaoRepete() throws FalhaComunicacao {
        fonte.conectar();
        int antes = mestre.requisicoes.size();
        mestre.defeitoPor(EscravoModbusFalso.Defeito.EXCECAO_ENDERECO, 5);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> fonte.lerVarredura(1));
        assertEquals(ResultadoLeitura.EXCECAO_MODBUS, f.tipo());
        assertEquals(1, mestre.requisicoes.size() - antes);
    }

    @Test
    void conectarFalhaSeOMestreNaoResponde() {
        mestre.defeitoPor(EscravoModbusFalso.Defeito.MUDO, 99);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, fonte::conectar);
        assertEquals(ResultadoLeitura.TIMEOUT, f.tipo());
        assertFalse(fonte.conectado());
    }

    @Test
    void portaOcupadaOuRemovida() throws FalhaComunicacao {
        mestre.falharAoAbrir = true;
        assertEquals(ResultadoLeitura.PORTA_INDISPONIVEL, assertThrows(FalhaComunicacao.class, fonte::conectar).tipo());
        mestre.falharAoAbrir = false;
        fonte.conectar();
        mestre.defeitoPor(EscravoModbusFalso.Defeito.PORTA_CAI, 1);
        assertEquals(ResultadoLeitura.PORTA_INDISPONIVEL,
                assertThrows(FalhaComunicacao.class, () -> fonte.lerVarredura(1)).tipo());
    }

    @Test
    void escreveSetpointNoRegistradorDaValvula() throws FalhaComunicacao {
        fonte.conectar();
        fonte.escreverSetpoint(12, 50);
        assertEquals(50, mestre.holding.get(11));
        byte[] ultima = mestre.requisicoes.get(mestre.requisicoes.size() - 1);
        assertEquals(6, ultima[1]);
    }

    @Test
    void recusaSetpointQueOMestreNaoAceita() throws FalhaComunicacao {
        fonte.conectar();
        int antes = mestre.requisicoes.size();
        assertThrows(IllegalArgumentException.class, () -> fonte.escreverSetpoint(1, 200));
        assertThrows(IllegalArgumentException.class, () -> fonte.escreverSetpoint(1, 0));
        assertEquals(antes, mestre.requisicoes.size());
    }

    @Test
    void excecaoNaEscritaChegaAoApp() throws FalhaComunicacao {
        fonte.conectar();
        mestre.defeitoPor(EscravoModbusFalso.Defeito.EXCECAO_ENDERECO, 1);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> fonte.escreverSetpoint(1, 30));
        assertEquals(ResultadoLeitura.EXCECAO_MODBUS, f.tipo());
    }
}
