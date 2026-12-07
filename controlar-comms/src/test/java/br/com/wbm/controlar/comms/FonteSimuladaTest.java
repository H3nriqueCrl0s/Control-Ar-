package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.CategoriaErro;
import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.Varredura;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FonteSimuladaTest {
    @Test
    void mostraTodosOsEstadosDoCard() throws FalhaComunicacao {
        FonteSimulada s = new FonteSimulada(new Random(1), 0, 0, Clock.systemUTC());
        assertThrows(FalhaComunicacao.class, () -> s.lerVarredura(20));
        s.conectar();
        Varredura v = s.lerVarredura(20);
        assertEquals(20, v.leituras().size());
        assertEquals(CategoriaErro.ERRO_VALVULA, v.valvula(4).orElseThrow().categoriaErro());
        assertEquals(CategoriaErro.SEM_COMUNICACAO, v.valvula(7).orElseThrow().categoriaErro());
        assertEquals(CategoriaErro.MANUAL_LOCAL, v.valvula(9).orElseThrow().categoriaErro());
        assertTrue(v.valvula(12).orElseThrow().emStandby());
        assertTrue(v.valvula(19).orElseThrow().naoCadastrada());
        assertTrue(v.leituras().stream().filter(l -> l.no() <= 18).noneMatch(l -> l.naoCadastrada()));
    }

    @Test
    void mestreDesligadoDaTimeoutAteReligar() throws FalhaComunicacao {
        FonteSimulada s = new FonteSimulada(new Random(1), 0, 0, Clock.systemUTC());
        s.conectar();
        s.definirMestreDesligado(true);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class, () -> s.lerVarredura(5));
        assertEquals(br.com.wbm.controlar.core.ResultadoLeitura.TIMEOUT, f.tipo());
        s.definirMestreDesligado(false);
        assertTrue(s.lerVarredura(5).sucesso());
    }

    @Test
    void chanceDeTimeoutTotal() {
        FonteSimulada s = new FonteSimulada(new Random(1), 0, 0, Clock.systemUTC());
        s.conectar();
        s.definirChanceTimeout(1.0);
        assertThrows(FalhaComunicacao.class, () -> s.lerVarredura(1));
        assertThrows(IllegalArgumentException.class, () -> s.definirChanceTimeout(1.5));
    }
}
