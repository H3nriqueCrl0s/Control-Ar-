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
public record InfoValvulaWifi(int valvula, long ciclos, String versao, Instant lidoEm, int idNaValvula) {

    /** Sem o ID da página da válvula (0 = não lido). */
    public InfoValvulaWifi(int valvula, long ciclos, String versao, Instant lidoEm) {
        this(valvula, ciclos, versao, lidoEm, 0);
    }

    /** O ID configurado na válvula é diferente da posição dela no app/mestre? */
    public boolean idDiferente() {
        return idNaValvula > 0 && idNaValvula != valvula;
    }

    private static final Pattern CICLOS = Pattern.compile("CICLOS TOTAIS:\\s*(\\d+)");
    private static final Pattern ID = Pattern.compile("VALVULA ID:\\s*(\\d+)");
    private static final Pattern VERSAO = Pattern.compile("VERSAO FIRMWARE:\\s*(.+?)\\s*$", Pattern.MULTILINE);

    /** Lê o relatório da válvula; vazio se ele não tem a linha de ciclos. */
    public static Optional<InfoValvulaWifi> ler(int valvula, String relatorio, Instant agora) {
        Matcher c = CICLOS.matcher(relatorio);
        if (!c.find()) {
            return Optional.empty();
        }
        Matcher v = VERSAO.matcher(relatorio);
        String versao = v.find() ? v.group(1) : "";
        Matcher i = ID.matcher(relatorio);
        int id = i.find() ? Integer.parseInt(i.group(1)) : 0;
        return Optional.of(new InfoValvulaWifi(valvula, Long.parseLong(c.group(1)), versao, agora, id));
    }

    /** Texto para guardar entre aberturas do app. */
    public String gravar() {
        return ciclos + ";" + lidoEm + ";" + idNaValvula + ";" + versao.replace(";", ",");
    }

    public static Optional<InfoValvulaWifi> carregar(int valvula, String texto) {
        if (texto == null || texto.isBlank()) {
            return Optional.empty();
        }
        try {
            String[] p = texto.split(";", 4);
            if (p.length == 4) {
                return Optional.of(new InfoValvulaWifi(valvula, Long.parseLong(p[0]), p[3], Instant.parse(p[1]),
                        Integer.parseInt(p[2])));
            }
            // formato antigo (sem ID): ciclos;data;versão
            return Optional.of(new InfoValvulaWifi(valvula, Long.parseLong(p[0]), p.length > 2 ? p[2] : "",
                    Instant.parse(p[1])));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
