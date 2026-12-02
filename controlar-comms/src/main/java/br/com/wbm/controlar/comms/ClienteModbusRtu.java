package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.ResultadoLeitura;

import java.io.IOException;

/** Mestre Modbus RTU sobre um {@link CanalSerial}: leituras e escrita de um registrador (setpoint). */
public final class ClienteModbusRtu {
    private final CanalSerial canal;
    private final int deviceId;
    private final int timeoutMs;
    private final int tentativas;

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
        synchronized (canal.trava()) {
            return lerTravado(funcao, endereco, quantidade);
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
        synchronized (canal.trava()) {
            escreverTravado(endereco, valor);
        }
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
