package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.ResultadoLeitura;

import java.io.IOException;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/** Mestre Modbus RTU sobre um {@link CanalSerial}: leituras e escrita de um registrador (setpoint). */
public final class ClienteModbusRtu {
    private final CanalSerial canal;
    private final int deviceId;
    private final int timeoutMs;
    private final int tentativas;
    private final Lock travaPropria = new ReentrantLock(true);

    private interface Transacao<T> {
        T rodar() throws FalhaComunicacao;
    }

    public ClienteModbusRtu(CanalSerial canal, int deviceId, int timeoutMs, int tentativas) {
        this.canal = canal;
        this.deviceId = deviceId;
        this.timeoutMs = timeoutMs;
        this.tentativas = tentativas;
    }

    /**
     * Lê {@code quantidade} registradores a partir de {@code endereco}, repetindo em timeout ou erro de CRC.
     * Exceção Modbus não é repetida: o mestre respondeu, só recusou o pedido.
     */
    public int[] ler(FuncaoLeitura funcao, int endereco, int quantidade) throws FalhaComunicacao {
        return comPorta(() -> lerTravado(funcao, endereco, quantidade));
    }

    /**
     * Roda uma pergunta/resposta com a porta só para este mestre. Na porta compartilhada, deixa o barramento em
     * silêncio um instante antes de passar a vez para o próximo mestre.
     */
    private <T> T comPorta(Transacao<T> t) throws FalhaComunicacao {
        Lock trava = canal.trava();
        if (trava == null) {
            trava = travaPropria;
        }
        try {
            trava.lockInterruptibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Leitura interrompida", e);
        }
        try {
            return t.rodar();
        } finally {
            try {
                long silencio = canal.silencioEntreQuadrosMs();
                if (silencio > 0) {
                    Thread.sleep(silencio);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                trava.unlock();
            }
        }
    }

    private int[] lerTravado(FuncaoLeitura funcao, int endereco, int quantidade) throws FalhaComunicacao {
        byte[] requisicao = QuadroModbus.requisicaoLeitura(deviceId, funcao, endereco, quantidade);
        FalhaComunicacao ultima = null;
        for (int t = 1; t <= tentativas; t++) {
            try {
                canal.limparEntrada();
                canal.escrever(requisicao);
                return lerResposta(funcao, quantidade);
            } catch (IOException e) {
                throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, e.getMessage(), e);
            } catch (FalhaComunicacao f) {
                if (f.tipo() == ResultadoLeitura.EXCECAO_MODBUS || f.tipo() == ResultadoLeitura.PORTA_INDISPONIVEL) {
                    throw f;
                }
                ultima = f;
            }
        }
        throw ultima;
    }

    /**
     * Escreve um registrador (função 06). Repete em timeout ou CRC: reescrever o mesmo valor não muda nada.
     */
    public void escrever(int endereco, int valor) throws FalhaComunicacao {
        comPorta(() -> {
            escreverTravado(endereco, valor);
            return null;
        });
    }

    private void escreverTravado(int endereco, int valor) throws FalhaComunicacao {
        byte[] requisicao = QuadroModbus.requisicaoEscrita(deviceId, endereco, valor);
        FalhaComunicacao ultima = null;
        for (int t = 1; t <= tentativas; t++) {
            try {
                canal.limparEntrada();
                canal.escrever(requisicao);
                byte[] buf = new byte[8];
                long inicio = System.nanoTime();
                lerExato(buf, 0, 3, inicio);
                int total = ((buf[1] & 0xFF) & 0x80) != 0 ? 5 : 8;
                lerExato(buf, 3, total - 3, inicio);
                QuadroModbus.conferirEcoEscrita(buf, total, requisicao);
                return;
            } catch (IOException e) {
                throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, e.getMessage(), e);
            } catch (FalhaComunicacao f) {
                if (f.tipo() == ResultadoLeitura.EXCECAO_MODBUS || f.tipo() == ResultadoLeitura.PORTA_INDISPONIVEL) {
                    throw f;
                }
                ultima = f;
            }
        }
        throw ultima;
    }

    private int[] lerResposta(FuncaoLeitura funcao, int quantidade) throws IOException, FalhaComunicacao {
        byte[] buf = new byte[5 + 2 * quantidade];
        long inicio = System.nanoTime();
        lerExato(buf, 0, 3, inicio);
        int total = ((buf[1] & 0xFF) & 0x80) != 0 ? 5 : 5 + (buf[2] & 0xFF);
        if (total > buf.length) {
            // Resposta maior que o esperado: lê o que couber e deixa o decodificador recusar.
            total = buf.length;
        }
        lerExato(buf, 3, total - 3, inicio);
        return QuadroModbus.decodificarResposta(buf, total, deviceId, funcao, quantidade);
    }

    private void lerExato(byte[] buf, int deslocamento, int tamanho, long inicioNanos)
            throws IOException, FalhaComunicacao {
        long restante = timeoutMs - (System.nanoTime() - inicioNanos) / 1_000_000;
        int n = restante > 0 ? canal.ler(buf, deslocamento, tamanho, restante) : 0;
        if (n < tamanho) {
            throw new FalhaComunicacao(ResultadoLeitura.TIMEOUT,
                    "Mestre ID " + deviceId + " não respondeu em " + timeoutMs + " ms");
        }
    }
}
