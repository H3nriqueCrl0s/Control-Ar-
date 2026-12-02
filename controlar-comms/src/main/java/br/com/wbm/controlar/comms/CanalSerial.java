package br.com.wbm.controlar.comms;

import java.io.IOException;

/** Transporte de bytes. Separado para poder testar o Modbus sem porta real. */
public interface CanalSerial extends AutoCloseable {

    void abrir() throws IOException;

    boolean aberto();

    void escrever(byte[] dados) throws IOException;

    /**
     * Lê até {@code tamanho} bytes, esperando no máximo {@code timeoutMs} no total.
     *
     * @return quantos bytes chegaram (menos que {@code tamanho} = timeout)
     */
    int ler(byte[] destino, int deslocamento, int tamanho, long timeoutMs) throws IOException;

    /** Descarta bytes velhos antes de uma nova requisição. */
    void limparEntrada() throws IOException;

    /** Objeto travado durante cada pergunta/resposta Modbus (porta compartilhada entre mestres). */
    default Object trava() {
        return this;
    }

    @Override
    void close();
}
