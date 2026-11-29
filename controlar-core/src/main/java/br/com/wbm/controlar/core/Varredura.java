package br.com.wbm.controlar.core;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Resultado de uma leitura de todas as válvulas do ciclo.
 *
 * @param horario         quando a varredura terminou
 * @param tempoRespostaMs tempo total gasto falando com o mestre
 * @param resultado       OK ou o tipo da falha
 * @param detalhe         mensagem da falha (vazia quando OK)
 * @param leituras        uma leitura por válvula; vazia quando houve falha
 */
public record Varredura(Instant horario, long tempoRespostaMs, ResultadoLeitura resultado, String detalhe,
                        List<LeituraValvula> leituras) {

    public Varredura {
        Objects.requireNonNull(horario);
        Objects.requireNonNull(resultado);
        detalhe = detalhe == null ? "" : detalhe;
        leituras = List.copyOf(leituras);
    }

    public static Varredura ok(Instant horario, long tempoMs, List<LeituraValvula> leituras) {
        return new Varredura(horario, tempoMs, ResultadoLeitura.OK, "", leituras);
    }

    public static Varredura falha(Instant horario, long tempoMs, FalhaComunicacao falha) {
        return new Varredura(horario, tempoMs, falha.tipo(), falha.getMessage(), List.of());
    }

    public boolean sucesso() {
        return resultado == ResultadoLeitura.OK;
    }

    public Optional<LeituraValvula> valvula(int no) {
        return leituras.stream().filter(l -> l.no() == no).findFirst();
    }
}
