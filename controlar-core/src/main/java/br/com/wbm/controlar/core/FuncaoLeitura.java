package br.com.wbm.controlar.core;

/**
 * Funções Modbus que o app pode usar. Só existem funções de LEITURA:
 * o app nunca comanda válvulas (ERS RNF05).
 */
public enum FuncaoLeitura {
    /** 03 - Read Holding Registers. É a que a documentação do mestre cita. */
    FC03(0x03, "03"),
    /** 04 - Read Input Registers. Padrão Modbus para registradores 3xxxx. */
    FC04(0x04, "04");

    private final int codigo;
    private final String rotulo;

    FuncaoLeitura(int codigo, String rotulo) {
        this.codigo = codigo;
        this.rotulo = rotulo;
    }

    public int codigo() {
        return codigo;
    }

    public String rotulo() {
        return rotulo;
    }
}
