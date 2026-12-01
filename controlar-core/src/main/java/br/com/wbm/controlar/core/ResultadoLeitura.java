package br.com.wbm.controlar.core;

/** Resultado de uma tentativa de leitura do mestre. */
public enum ResultadoLeitura {
    OK("OK"),
    TIMEOUT("TIMEOUT"),
    ERRO_CRC("ERRO_CRC"),
    EXCECAO_MODBUS("EXCECAO_MODBUS"),
    RESPOSTA_INVALIDA("RESPOSTA_INVALIDA"),
    PORTA_INDISPONIVEL("PORTA_INDISPONIVEL");

    private final String rotulo;

    ResultadoLeitura(String rotulo) {
        this.rotulo = rotulo;
    }

    /** Texto usado no relatório e no log. */
    public String rotulo() {
        return rotulo;
    }

    /** Falhas em que a porta precisa ser fechada e reaberta. */
    public boolean exigeReconexao() {
        return this == PORTA_INDISPONIVEL;
    }
}
