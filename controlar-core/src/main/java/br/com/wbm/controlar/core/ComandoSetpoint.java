package br.com.wbm.controlar.core;

/**
 * Setpoint enviado pelo app a uma válvula, escrito no registrador 40001 + (válvula - 1) do mestre.
 * Valores aceitos pelo firmware rev2_4: 1 a 100 (%), 150 (standby), 199 (reset de erros) e
 * 250 (reset do erro 6). O mestre ignora 0 e recusa 200, então o app também recusa.
 * Com o mestre em simulação (códigos 20 a 27) ele ignora setpoint vindo do Modbus.
 */
public final class ComandoSetpoint {
    public static final int REGISTRADOR_INICIAL = 40001;
    public static final int STANDBY = 150;
    public static final int RESET_ERROS = 199;
    public static final int RESET_ERRO_6 = 250;

    private ComandoSetpoint() {
    }

    public static boolean valido(int valor) {
        return (valor >= 1 && valor <= 100) || valor == STANDBY || valor == RESET_ERROS || valor == RESET_ERRO_6;
    }

    public static void validar(int valvula, int valor) {
        if (valvula < 1 || valvula > 20) {
            throw new IllegalArgumentException("Válvula fora de 1 a 20: " + valvula);
        }
        if (!valido(valor)) {
            throw new IllegalArgumentException("Setpoint " + valor + " não aceito. Use 1 a 100, 150 (standby), "
                    + "199 (reset de erros) ou 250 (reset do erro 6).");
        }
    }

    /** Endereço Modbus do setpoint da válvula: 40001 vai como 0. */
    public static int endereco(int valvula) {
        return valvula - 1;
    }

    public static int registrador(int valvula) {
        return REGISTRADOR_INICIAL + valvula - 1;
    }

    /** Texto para a confirmação e o relatório: "50 %", "150 (standby)". */
    public static String descrever(int valor) {
        return switch (valor) {
            case STANDBY -> "150 (standby)";
            case RESET_ERROS -> "199 (reset de erros)";
            case RESET_ERRO_6 -> "250 (reset do erro 6)";
            default -> valor + " %";
        };
    }
}
