package br.com.wbm.controlar.core;

/**
 * Valores de uma válvula numa varredura, como o mestre informou.
 *
 * @param no          número da válvula no mestre, 1 a 20
 * @param setpoint    setpoint (retorno), % 0 a 100; 150 = standby
 * @param posicao     posição, % de abertura
 * @param erro        código de erro (ver {@link CodigosErro})
 * @param temperatura temperatura em °C
 */
public record LeituraValvula(int no, int setpoint, int posicao, int erro, int temperatura) {

    public static final int SETPOINT_STANDBY = 150;

    public CategoriaErro categoriaErro() {
        return CodigosErro.classificar(erro);
    }

    public boolean emStandby() {
        return setpoint == SETPOINT_STANDBY;
    }

    /**
     * Válvula que o mestre não tem cadastrada (número acima da quantidade configurada nele).
     *
     * <p>O mestre só escreve os registradores das válvulas 1 até a quantidade cadastrada; os das outras ficam
     * zerados desde o boot (erro 0, posição 0, temperatura 0, setpoint 0), o que parecia "válvula ok".
     * Uma válvula cadastrada nunca tem retorno de setpoint 0: o mestre só aceita 1 a 100 ou 150 e troca o 0
     * da memória por 150 no boot. Por isso setpoint 0 identifica a válvula não cadastrada sem mexer no firmware.
     */
    public boolean naoCadastrada() {
        return setpoint == 0;
    }
}
