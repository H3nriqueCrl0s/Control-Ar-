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
}
