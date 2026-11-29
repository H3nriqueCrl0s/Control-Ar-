package br.com.wbm.controlar.core;

/** Falha ao falar com o mestre. O tipo diz o que aconteceu. */
public class FalhaComunicacao extends Exception {
    private final ResultadoLeitura tipo;

    public FalhaComunicacao(ResultadoLeitura tipo, String mensagem) {
        super(mensagem);
        if (tipo == ResultadoLeitura.OK) {
            throw new IllegalArgumentException("Falha não pode ter tipo OK");
        }
        this.tipo = tipo;
    }

    public FalhaComunicacao(ResultadoLeitura tipo, String mensagem, Throwable causa) {
        this(tipo, mensagem);
        initCause(causa);
    }

    public ResultadoLeitura tipo() {
        return tipo;
    }
}
