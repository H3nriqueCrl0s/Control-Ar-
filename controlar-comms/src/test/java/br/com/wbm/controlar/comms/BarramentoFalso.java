package br.com.wbm.controlar.comms;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Um par de fios RS-485 com vários mestres ligados (cada um com seu ID). A pergunta vai para todos;
 * só o mestre do ID responde. Detecta duas perguntas ao mesmo tempo (o que embaralharia as respostas).
 */
final class BarramentoFalso implements CanalSerial {
    final Map<Integer, EscravoModbusFalso> mestres = new HashMap<>();
    final AtomicInteger aberturas = new AtomicInteger();
    final AtomicInteger colisoes = new AtomicInteger();
    private final AtomicInteger emUso = new AtomicInteger();
    private EscravoModbusFalso respondendo;
    volatile boolean aberto;

    BarramentoFalso com(EscravoModbusFalso m) {
        mestres.put(m.deviceId, m);
        return this;
    }

    @Override
    public void abrir() throws IOException {
        aberturas.incrementAndGet();
        aberto = true;
        for (var m : mestres.values()) {
            m.abrir();
        }
    }

    @Override
    public boolean aberto() {
        return aberto;
    }

    @Override
    public synchronized void escrever(byte[] dados) throws IOException {
        if (!aberto) {
            throw new IOException("fechada");
        }
        if (emUso.incrementAndGet() > 1) {
            colisoes.incrementAndGet();
        }
        respondendo = mestres.get(dados[0] & 0xFF);
        for (var m : mestres.values()) {
            m.escrever(dados);
        }
    }

    @Override
    public int ler(byte[] destino, int deslocamento, int tamanho, long timeoutMs) throws IOException {
        if (!aberto) {
            throw new IOException("fechada");
        }
        EscravoModbusFalso r;
        synchronized (this) {
            r = respondendo;
        }
        int n = r == null ? 0 : r.ler(destino, deslocamento, tamanho, timeoutMs);
        if (n < tamanho) {
            Thread.yield(); // "esperou" o timeout
        }
        return n;
    }

    @Override
    public void limparEntrada() {
        emUso.set(0);
        for (var m : mestres.values()) {
            m.limparEntrada();
        }
    }

    @Override
    public void close() {
        aberto = false;
    }
}
