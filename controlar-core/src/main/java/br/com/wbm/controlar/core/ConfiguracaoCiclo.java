package br.com.wbm.controlar.core;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * O que o operador informa antes de um ciclo de monitoramento (ERS RF15, RF23).
 *
 * @param operador nome de quem conduz o ciclo
 * @param series   válvulas do ciclo: número no mestre (1 a 20) para nº de série
 * @param duracao  duração planejada; vazio = até o operador encerrar
 * @param pasta    onde os relatórios serão salvos
 */
public record ConfiguracaoCiclo(String operador, Map<Integer, NumeroSerie> series, Optional<Duration> duracao, Path pasta) {

    public ConfiguracaoCiclo {
        Objects.requireNonNull(operador, "operador");
        Objects.requireNonNull(series, "series");
        Objects.requireNonNull(duracao, "duracao");
        Objects.requireNonNull(pasta, "pasta");
        operador = operador.strip();
        if (operador.isEmpty()) {
            throw new IllegalArgumentException("Informe o nome do operador.");
        }
        if (series.isEmpty()) {
            throw new IllegalArgumentException("Informe o nº de série de pelo menos uma válvula.");
        }
        for (int no : series.keySet()) {
            if (no < 1 || no > 20) {
                throw new IllegalArgumentException("Válvula fora de 1 a 20: " + no);
            }
        }
        long repetidos = series.values().stream().distinct().count();
        if (repetidos != series.size()) {
            throw new IllegalArgumentException("O mesmo nº de série foi usado em duas válvulas.");
        }
        duracao.ifPresent(d -> {
            if (d.isNegative() || d.isZero()) {
                throw new IllegalArgumentException("A duração do ciclo deve ser maior que zero.");
            }
        });
        series = Collections.unmodifiableMap(new TreeMap<>(series));
    }
}
