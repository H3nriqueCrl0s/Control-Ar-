package br.com.wbm.controlar.core;

public enum Paridade {
    NENHUMA('N'),
    PAR('E'),
    IMPAR('O');

    private final char letra;

    Paridade(char letra) {
        this.letra = letra;
    }

    /** Letra usada na notação 8N1, 8E1, 8O1. */
    public char letra() {
        return letra;
    }
}
