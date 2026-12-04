package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServicoLeituraTest {

    /** Fonte roteirizada: cada chamada consome o próximo passo do roteiro. */
    static final class FonteRoteiro implements FonteDeDados {
        final Deque<Object> roteiroConexao = new ArrayDeque<>();
        final Deque<Object> roteiroLeitura = new ArrayDeque<>();
        boolean conectado;
        int desconexoes;
        final List<int[]> setpoints = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void escreverSetpoint(int valvula, int valor) {
            setpoints.add(new int[]{valvula, valor});
        }

        @Override
        public void conectar() throws FalhaComunicacao {
            Object passo = roteiroConexao.poll();
            if (passo instanceof FalhaComunicacao f) {
                throw f;
            }
            conectado = true;
        }

        @Override
        public void desconectar() {
            conectado = false;
            desconexoes++;
        }

        @Override
        public boolean conectado() {
            return conectado;
        }

        @Override
        public Varredura lerVarredura(int quantidade) throws FalhaComunicacao {
            Object passo = roteiroLeitura.poll();
            if (passo instanceof FalhaComunicacao f) {
                throw f;
            }
            return Varredura.ok(Instant.EPOCH, 5, List.of(new LeituraValvula(1, 50, 50, 0, 30)));
        }

        @Override
        public String descricao() {
            return "roteiro";
        }
    }

    static class Registro implements ServicoLeitura.Ouvinte {
        final List<Varredura> varreduras = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<EstadoConexao> estados = java.util.Collections.synchronizedList(new ArrayList<>());

        @Override
        public void aoLerVarredura(Varredura v) {
            varreduras.add(v);
        }

        @Override
        public void aoMudarEstado(EstadoConexao e, String d) {
            estados.add(e);
        }
    }

    private final Clock relogio = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    @Test
    void conectaELeNoPrimeiroPasso() {
        FonteRoteiro f = new FonteRoteiro();
        Registro r = new Registro();
        ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofSeconds(1), r, relogio);
        s.passo();
        assertEquals(List.of(EstadoConexao.CONECTADO), r.estados);
        assertEquals(1, r.varreduras.size());
        assertTrue(r.varreduras.get(0).sucesso());
    }

    /** Relógio que o teste avança. */
    static final class RelogioMovel extends Clock {
        Instant agora = Instant.EPOCH;

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    @Test
    void leFirmwareAoConectarEDepoisUmaVezPorMinuto() {
        FonteRoteiro f = new FonteRoteiro();
        List<VersoesFirmware> lidas = new ArrayList<>();
        Registro r = new Registro() {
            @Override
            public void aoLerFirmware(VersoesFirmware v) {
                lidas.add(v);
            }
        };
        RelogioMovel rel = new RelogioMovel();
        ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofSeconds(1), r, rel);
        s.passo(); // conecta, lê e pede firmware
        assertEquals(1, lidas.size());
        rel.agora = rel.agora.plusSeconds(30);
        s.passo();
        assertEquals(1, lidas.size());
        rel.agora = rel.agora.plusSeconds(31);
        s.passo();
        assertEquals(2, lidas.size());
        assertFalse(lidas.get(0).suportado()); // fonte sem firmware: padrão "não suportado"
    }

    @Test
    void timeoutViraVarreduraDeFalhaSemDesconectar() {
        FonteRoteiro f = new FonteRoteiro();
        f.roteiroLeitura.add("ok");
        f.roteiroLeitura.add(new FalhaComunicacao(ResultadoLeitura.TIMEOUT, "sem resposta"));
        Registro r = new Registro();
        ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofSeconds(1), r, relogio);
        s.passo();
        s.passo();
        assertEquals(ResultadoLeitura.TIMEOUT, r.varreduras.get(1).resultado());
        assertTrue(f.conectado);
        assertEquals(EstadoConexao.CONECTADO, s.estado());
    }

    @Test
    void mestreSemRespostaEsperaAntesDePerguntarDeNovo() {
        FonteRoteiro f = new FonteRoteiro();
        f.roteiroLeitura.add("ok");
        for (int i = 0; i < 4; i++) {
            f.roteiroLeitura.add(new FalhaComunicacao(ResultadoLeitura.TIMEOUT, "sem resposta"));
        }
        RelogioMovel relogioMovel = new RelogioMovel();
        Registro r = new Registro();
        ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofSeconds(1), r, relogioMovel);
        s.passo(); // conecta e lê ok
        s.passo();
        s.passo();
        s.passo(); // 3ª falha seguida: passa a esperar
        assertEquals(4, r.varreduras.size());
        relogioMovel.agora = relogioMovel.agora.plusSeconds(5);
        s.passo(); // ainda esperando: não pergunta (porta livre para os outros mestres)
        assertEquals(4, r.varreduras.size());
        relogioMovel.agora = relogioMovel.agora.plus(ServicoLeitura.ESPERA_SEM_RESPOSTA);
        s.passo(); // tenta de novo
        assertEquals(5, r.varreduras.size());
        relogioMovel.agora = relogioMovel.agora.plusSeconds(1);
        s.passo(); // continua sem resposta: volta a esperar
        assertEquals(5, r.varreduras.size());
        relogioMovel.agora = relogioMovel.agora.plus(ServicoLeitura.ESPERA_SEM_RESPOSTA);
        s.passo(); // mestre voltou
        assertTrue(r.varreduras.get(r.varreduras.size() - 1).sucesso());
        relogioMovel.agora = relogioMovel.agora.plusSeconds(1);
        s.passo(); // ritmo normal de novo
        assertEquals(7, r.varreduras.size());
        assertTrue(f.conectado);
    }

    @Test
    void portaCaidaReconectaNoPassoSeguinte() {
        FonteRoteiro f = new FonteRoteiro();
        f.roteiroLeitura.add("ok");
        f.roteiroLeitura.add(new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "USB removido"));
        f.roteiroConexao.add("ok");
        f.roteiroConexao.add(new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "ainda fora"));
        f.roteiroConexao.add("ok");
        Registro r = new Registro();
        ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofSeconds(1), r, relogio);
        s.passo(); // conecta e lê
        s.passo(); // porta cai
        assertFalse(f.conectado);
        assertEquals(EstadoConexao.RECONECTANDO, s.estado());
        s.passo(); // tentativa falha
        assertEquals(EstadoConexao.RECONECTANDO, s.estado());
        s.passo(); // volta
        assertEquals(EstadoConexao.CONECTADO, s.estado());
        assertTrue(r.varreduras.get(r.varreduras.size() - 1).sucesso());
    }

    @Test
    void rodaNumaThreadPropria() throws Exception {
        FonteRoteiro f = new FonteRoteiro();
        Registro r = new Registro();
        try (ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofMillis(10), r)) {
            s.iniciar();
            long limite = System.currentTimeMillis() + 2000;
            while (r.varreduras.size() < 3 && System.currentTimeMillis() < limite) {
                Thread.sleep(10);
            }
        }
        assertTrue(r.varreduras.size() >= 3);
        assertEquals(EstadoConexao.DESCONECTADO, r.estados.get(r.estados.size() - 1));
    }

    @Test
    void enviaSetpointNaThreadDeLeitura() throws Exception {
        FonteRoteiro f = new FonteRoteiro();
        Registro r = new Registro();
        try (ServicoLeitura s = new ServicoLeitura(f, 1, Duration.ofMillis(10), r)) {
            assertThrows(java.util.concurrent.ExecutionException.class,
                    () -> s.enviarSetpoint(3, 40).get(1, java.util.concurrent.TimeUnit.SECONDS));
            s.iniciar();
            long limite = System.currentTimeMillis() + 2000;
            while (!f.conectado && System.currentTimeMillis() < limite) {
                Thread.sleep(10);
            }
            s.enviarSetpoint(3, 40).get(2, java.util.concurrent.TimeUnit.SECONDS);
            assertThrows(IllegalArgumentException.class, () -> s.enviarSetpoint(3, 200));
        }
        assertEquals(1, f.setpoints.size());
        assertArrayEquals(new int[]{3, 40}, f.setpoints.get(0));
    }
}
