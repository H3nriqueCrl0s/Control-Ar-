package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.Paridade;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.Varredura;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.jupiter.api.Assertions.*;

/** Três mestres (IDs 120, 105 e 109) no mesmo conversor USB/RS-485, como no campo. */
class TresMestresMesmaPortaTest {
    private final MapaRegistradores mapa = MapaRegistradores.padrao();

    private static ConfiguracaoSerial cfg(String porta, int id) {
        return new ConfiguracaoSerial(porta, 19200, 8, Paridade.NENHUMA, 1, id, 100, 2, 1000, FuncaoLeitura.FC04);
    }

    /** Cada mestre tem a posição da válvula 1 igual ao próprio ID, para conferir que a resposta é de quem foi perguntado. */
    private static EscravoModbusFalso mestre(int id) {
        EscravoModbusFalso m = new EscravoModbusFalso(id);
        m.registradores.put(20, id);
        return m;
    }

    private FonteModbusRtu fonte(String porta, int id, BarramentoFalso bus) {
        return new FonteModbusRtu(cfg(porta, id), mapa, c -> new CanalCompartilhado(c, x -> bus),
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    }

    @Test
    void umaPortaSoECadaMestreRespondeOSeu() throws FalhaComunicacao {
        BarramentoFalso bus = new BarramentoFalso().com(mestre(120)).com(mestre(105)).com(mestre(109));
        var f120 = fonte("COMBUS1", 120, bus);
        var f105 = fonte("COMBUS1", 105, bus);
        var f109 = fonte("COMBUS1", 109, bus);
        f120.conectar();
        f105.conectar();
        f109.conectar();
        assertEquals(1, bus.aberturas.get(), "a porta abre uma vez só");
        assertEquals(3, CanalCompartilhado.usuarios("COMBUS1"));
        assertEquals(120, f120.lerVarredura(1).leituras().get(0).posicao());
        assertEquals(105, f105.lerVarredura(1).leituras().get(0).posicao());
        assertEquals(109, f109.lerVarredura(1).leituras().get(0).posicao());
        f120.desconectar();
        f105.desconectar();
        f109.desconectar();
        assertEquals(0, CanalCompartilhado.usuarios("COMBUS1"));
    }

    @Test
    void mestreDesligadoNaoDerrubaOsOutros() throws FalhaComunicacao {
        EscravoModbusFalso m105 = mestre(105);
        BarramentoFalso bus = new BarramentoFalso().com(mestre(120)).com(m105).com(mestre(109));
        var f120 = fonte("COMBUS2", 120, bus);
        var f105 = fonte("COMBUS2", 105, bus);
        var f109 = fonte("COMBUS2", 109, bus);
        f120.conectar();
        f105.conectar();
        f109.conectar();
        m105.defeito = EscravoModbusFalso.Defeito.MUDO; // mestre 105 desligado
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> f105.lerVarredura(1));
        assertEquals(ResultadoLeitura.TIMEOUT, f.tipo());
        assertTrue(f105.conectado(), "timeout não fecha a porta dos outros");
        assertTrue(f120.lerVarredura(1).sucesso());
        assertTrue(f109.lerVarredura(1).sucesso());
        f120.desconectar();
        f105.desconectar();
        f109.desconectar();
    }

    @Test
    void leiturasAoMesmoTempoNaoSeMisturam() throws Exception {
        BarramentoFalso bus = new BarramentoFalso().com(mestre(120)).com(mestre(105)).com(mestre(109));
        List<FonteModbusRtu> fontes = List.of(fonte("COMBUS3", 120, bus), fonte("COMBUS3", 105, bus), fonte("COMBUS3", 109, bus));
        for (var f : fontes) {
            f.conectar();
        }
        var erros = new ConcurrentLinkedQueue<String>();
        List<Thread> threads = fontes.stream().map(f -> Thread.ofPlatform().start(() -> {
            for (int i = 0; i < 30; i++) {
                try {
                    Varredura v = f.lerVarredura(1);
                    int esperado = Integer.parseInt(f.descricao().replaceAll(".*ID (\\d+).*", "$1"));
                    if (v.leituras().get(0).posicao() != esperado) {
                        erros.add("misturou: " + v.leituras().get(0).posicao() + " em vez de " + esperado);
                    }
                } catch (FalhaComunicacao e) {
                    erros.add(e.getMessage());
                }
            }
        })).toList();
        for (Thread t : threads) {
            t.join();
        }
        assertEquals(List.of(), List.copyOf(erros));
        assertEquals(0, bus.colisoes.get(), "duas perguntas no fio ao mesmo tempo");
        fontes.forEach(FonteModbusRtu::desconectar);
    }

    @Test
    void conversorDesconectadoReabreSemEsperarTodosSairem() throws FalhaComunicacao {
        BarramentoFalso bus = new BarramentoFalso().com(mestre(120)).com(mestre(109));
        var f120 = fonte("COMBUS4", 120, bus);
        var f109 = fonte("COMBUS4", 109, bus);
        f120.conectar();
        f109.conectar();
        bus.close(); // USB arrancado
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> f120.lerVarredura(1));
        assertEquals(ResultadoLeitura.PORTA_INDISPONIVEL, f.tipo());
        f120.desconectar();
        // Mestre 109 ainda não percebeu a queda, mas o 120 já consegue reabrir.
        f120.conectar();
        assertEquals(2, bus.aberturas.get());
        assertTrue(f120.lerVarredura(1).sucesso());
        assertFalse(f109.conectado(), "o 109 vê a porta antiga como fechada e reconecta");
        f109.desconectar();
        f109.conectar();
        assertTrue(f109.lerVarredura(1).sucesso());
        assertEquals(2, CanalCompartilhado.usuarios("COMBUS4"));
        f120.desconectar();
        f109.desconectar();
        assertEquals(0, CanalCompartilhado.usuarios("COMBUS4"));
    }
}
