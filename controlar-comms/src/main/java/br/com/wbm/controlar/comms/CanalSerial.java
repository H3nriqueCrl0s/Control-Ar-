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

    /**
     * Trava da porta durante cada pergunta/resposta Modbus. Na porta compartilhada entre mestres é a mesma
     * trava para todos e é justa (quem pediu primeiro usa primeiro), então um mestre não monopoliza o barramento.
     * {@code null} = porta de um mestre só (o cliente usa uma trava própria).
     */
    default java.util.concurrent.locks.Lock trava() {
        return null;
    }

    /**
     * Silêncio mínimo no barramento depois de cada resposta, antes da próxima pergunta (Modbus RTU pede
     * 3,5 caracteres). Importa quando vários mestres dividem o fio: dá tempo do mestre que respondeu soltar a linha.
     */
    default long silencioEntreQuadrosMs() {
        return 0;
    }

    @Override
    void close();
}
