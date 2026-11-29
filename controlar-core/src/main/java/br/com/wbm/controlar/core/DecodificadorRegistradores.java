package br.com.wbm.controlar.core;

import java.util.ArrayList;
import java.util.List;

/** Converte os blocos de registradores lidos do mestre em leituras por válvula. */
public final class DecodificadorRegistradores {
    private DecodificadorRegistradores() {
    }

    /**
     * @param quantidade  válvulas no ciclo (1 a 20); válvula N = índice N - 1 de cada bloco
     * @param erros       bloco a partir de registrador.erro.base
     * @param posicoes    bloco a partir de registrador.posicao.base
     * @param temperaturas bloco a partir de registrador.temperatura.base
     * @param setpoints   bloco a partir de registrador.setpoint.base
     */
    public static List<LeituraValvula> decodificar(MapaRegistradores mapa, int quantidade, int[] erros,
                                                   int[] posicoes, int[] temperaturas, int[] setpoints) {
        exigirTamanho("erros", erros, quantidade);
        exigirTamanho("posicoes", posicoes, quantidade);
        exigirTamanho("temperaturas", temperaturas, quantidade);
        exigirTamanho("setpoints", setpoints, quantidade);
        List<LeituraValvula> lista = new ArrayList<>(quantidade);
        for (int i = 0; i < quantidade; i++) {
            int temp = mapa.temperaturaComSinal() ? (short) temperaturas[i] : temperaturas[i] & 0xFFFF;
            lista.add(new LeituraValvula(i + 1, setpoints[i] & 0xFFFF, posicoes[i] & 0xFFFF, erros[i] & 0xFFFF, temp));
        }
        return lista;
    }

    private static void exigirTamanho(String nome, int[] bloco, int quantidade) {
        if (bloco == null || bloco.length < quantidade) {
            throw new IllegalArgumentException("Bloco " + nome + " menor que " + quantidade);
        }
    }
}
