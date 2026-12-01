package br.com.wbm.controlar.core;

import java.time.Instant;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * O que o app lê da própria válvula em modo setup, no relatório {@code /?acao=baixar_logs} da página
 * dela: o contador de ciclos (vida útil acumulada, guardado pela válvula) e a versão do firmware.
 * Esses dados não passam pelo LoRa nem pelo mestre.
 */
public record InfoValvulaWifi(int valvula, long ciclos, String versao, Instant lidoEm) {
    private static final Pattern CICLOS = Pattern.compile("CICLOS TOTAIS:\\s*(\\d+)");
    private static final Pattern VERSAO = Pattern.compile("VERSAO FIRMWARE:\\s*(.+?)\\s*$", Pattern.MULTILINE);

    /** Lê o relatório da válvula; vazio se ele não tem a linha de ciclos. */
    public static Optional<InfoValvulaWifi> ler(int valvula, String relatorio, Instant agora) {
        Matcher c = CICLOS.matcher(relatorio);
        if (!c.find()) {
            return Optional.empty();
        }
        Matcher v = VERSAO.matcher(relatorio);
        String versao = v.find() ? v.group(1) : "";
        return Optional.of(new InfoValvulaWifi(valvula, Long.parseLong(c.group(1)), versao, agora));
    }

    /** Texto para guardar entre aberturas do app. */
    public String gravar() {
        return ciclos + ";" + lidoEm + ";" + versao.replace(";", ",");
    }

    public static Optional<InfoValvulaWifi> carregar(int valvula, String texto) {
        if (texto == null || texto.isBlank()) {
            return Optional.empty();
        }
        try {
            String[] p = texto.split(";", 3);
            return Optional.of(new InfoValvulaWifi(valvula, Long.parseLong(p[0]), p.length > 2 ? p[2] : "",
                    Instant.parse(p[1])));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
