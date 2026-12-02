package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.Paridade;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CanalCompartilhadoTest {
    static ConfiguracaoSerial cfg(String porta, int baud, int id) {
        return new ConfiguracaoSerial(porta, baud, 8, Paridade.NENHUMA, 1, id, 200, 3, 1000, FuncaoLeitura.FC04);
    }

    static class Contador implements CanalSerial {
        final AtomicInteger aberturas;
        final AtomicInteger fechamentos;
        boolean aberto;

        Contador(AtomicInteger a, AtomicInteger f) {
            aberturas = a;
            fechamentos = f;
        }

        public void abrir() { aberturas.incrementAndGet(); aberto = true; }
        public boolean aberto() { return aberto; }
        public void escrever(byte[] d) { }
        public int ler(byte[] d, int o, int t, long ms) { return 0; }
        public void limparEntrada() { }
        public void close() { fechamentos.incrementAndGet(); aberto = false; }
    }

    @Test
    void doisMestresNaMesmaPortaAbremUmaVezEFechamNoUltimo() throws IOException {
        AtomicInteger a = new AtomicInteger(), f = new AtomicInteger();
        var c1 = new CanalCompartilhado(cfg("COMT1", 19200, 101), x -> new Contador(a, f));
        var c2 = new CanalCompartilhado(cfg("comt1", 19200, 120), x -> new Contador(a, f));
        c1.abrir();
        c2.abrir();
        assertEquals(1, a.get());
        assertEquals(2, CanalCompartilhado.usuarios("COMT1"));
        assertSame(c1.trava(), c2.trava());
        c1.close();
        assertEquals(0, f.get());
        assertTrue(c2.aberto());
        c2.close();
        assertEquals(1, f.get());
        assertEquals(0, CanalCompartilhado.usuarios("COMT1"));
    }

    @Test
    void recusaBaudDiferenteNaMesmaPorta() throws IOException {
        AtomicInteger a = new AtomicInteger(), f = new AtomicInteger();
        var c1 = new CanalCompartilhado(cfg("COMT2", 19200, 101), x -> new Contador(a, f));
        var c2 = new CanalCompartilhado(cfg("COMT2", 9600, 120), x -> new Contador(a, f));
        c1.abrir();
        IOException e = assertThrows(IOException.class, c2::abrir);
        assertTrue(e.getMessage().contains("19200"), e.getMessage());
        c1.close();
        assertEquals(1, f.get());
    }

    @Test
    void portasDiferentesSaoIndependentes() throws IOException {
        AtomicInteger a = new AtomicInteger(), f = new AtomicInteger();
        var c1 = new CanalCompartilhado(cfg("COMT3", 19200, 101), x -> new Contador(a, f));
        var c2 = new CanalCompartilhado(cfg("COMT4", 9600, 120), x -> new Contador(a, f));
        c1.abrir();
        c2.abrir();
        assertEquals(2, a.get());
        assertNotSame(c1.trava(), c2.trava());
        c1.close();
        c2.close();
        assertEquals(2, f.get());
    }
}
