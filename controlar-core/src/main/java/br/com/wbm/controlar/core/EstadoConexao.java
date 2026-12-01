package br.com.wbm.controlar.core;

public enum EstadoConexao {
    DESCONECTADO("Desconectado"),
    CONECTANDO("Conectando"),
    CONECTADO("Conectado"),
    RECONECTANDO("Reconectando");

    private final String rotulo;

    EstadoConexao(String rotulo) {
        this.rotulo = rotulo;
    }

    public String rotulo() {
        return rotulo;
    }
}
