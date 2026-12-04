package br.com.wbm.controlar.core;

/**
 * De onde vêm as leituras: o mestre real (controlar-comms) ou um simulador.
 * A interface só conhece este contrato, nunca a serial.
 * Implementações não precisam ser thread-safe: o {@link ServicoLeitura} usa uma thread só.
 */
public interface FonteDeDados extends AutoCloseable {

    /** Abre a porta e confere se o mestre responde. */
    void conectar() throws FalhaComunicacao;

    void desconectar();

    boolean conectado();

    /** Lê as válvulas 1 a {@code quantidade}. */
    Varredura lerVarredura(int quantidade) throws FalhaComunicacao;

    /**
     * Escreve o setpoint de uma válvula no mestre (função 06). Já validado com {@link ComandoSetpoint}.
     * Fontes que não aceitam comando recusam.
     */
    default void escreverSetpoint(int valvula, int valor) throws FalhaComunicacao {
        throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA, "Esta fonte não aceita comandos");
    }

    /**
     * Lê as versões de firmware (registradores 30300 a 30370). Se o mestre ainda não tem esses
     * registradores (firmware antigo), devolve {@link VersoesFirmware#naoSuportado}.
     */
    default VersoesFirmware lerFirmware() throws FalhaComunicacao {
        return VersoesFirmware.naoSuportado(java.time.Instant.now());
    }

    /** Texto para o relatório e para a barra de estado. */
    String descricao();

    @Override
    default void close() {
        desconectar();
    }
}
