package br.com.wbm.controlar.core;

import java.time.Duration;
import java.time.Instant;

/**
 * Acompanha quando os valores de uma válvula mudaram pela última vez.
 * O mestre atualiza uma válvula por vez pelo LoRa (com 20 válvulas, cerca de 3 min cada),
 * então o operador precisa ver há quanto tempo o dado não muda para não achar que o app travou.
 */
public final class IdadeDado {
    private LeituraValvula ultima;
    private Instant desde;
    private boolean viuMudanca;

    /** Registra uma leitura boa. Devolve true quando algum valor mudou. */
    public boolean registrar(LeituraValvula leitura, Instant horario) {
        if (ultima == null) {
            ultima = leitura;
            desde = horario;
            return false;
        }
        if (ultima.equals(leitura)) {
            return false;
        }
        ultima = leitura;
        desde = horario;
        viuMudanca = true;
        return true;
    }

    /** Texto para o card, como "mudou há 2 min"; vazio antes da primeira leitura. */
    public String texto(Instant agora) {
        if (desde == null) {
            return "";
        }
        return (viuMudanca ? "mudou há " : "sem mudança há ") + formatar(Duration.between(desde, agora));
    }

    static String formatar(Duration d) {
        long s = Math.max(0, d.toSeconds());
        if (s < 60) {
            return s + " s";
        }
        long min = s / 60;
        if (min < 60) {
            return min + " min";
        }
        return (min / 60) + " h " + (min % 60) + " min";
    }
}
