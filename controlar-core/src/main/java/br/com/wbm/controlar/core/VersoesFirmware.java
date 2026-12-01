package br.com.wbm.controlar.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Versões de firmware que o mestre informa: a dele e a de cada válvula (registradores 30300 a 30370).
 *
 * <p>O build das válvulas tem o formato AAMMDDRR (ano, mês, dia, revisão). O mestre manda em dois
 * registradores: AAMM e DDRR. Uma válvula está desatualizada quando o build dela é menor que o mais
 * recente visto na rede.
 *
 * @param horario         quando foi lido
 * @param suportado       false quando o firmware do mestre ainda não tem esses registradores
 * @param versaoMestre    versão do mestre × 10 (31 = V3.1); 0 = desconhecida
 * @param buildMaisRecente build mais recente detectado na rede; 0 = nenhum
 * @param valvulas        uma entrada por válvula (1 a 20)
 */
public record VersoesFirmware(Instant horario, boolean suportado, int versaoMestre, long buildMaisRecente,
                              List<Valvula> valvulas) {

    /** Primeiro registrador do bloco de firmware no mestre. */
    public static final int REGISTRADOR_INICIAL = 30300;
    /** Quantidade de registradores lidos de uma vez (30300 a 30370). */
    public static final int QUANTIDADE_REGISTRADORES = 71;
    /** Minutos desde o último anúncio quando a válvula nunca anunciou. */
    public static final int NUNCA_ANUNCIOU = 65535;

    public enum Status {
        ATUALIZADA("Atualizada"),
        DESATUALIZADA("Desatualizada"),
        SEM_INFORMACAO("Sem informação");

        private final String rotulo;

        Status(String rotulo) {
            this.rotulo = rotulo;
        }

        public String rotulo() {
            return rotulo;
        }
    }

    /**
     * Firmware de uma válvula.
     *
     * @param no                  número da válvula, 1 a 20
     * @param build               AAMMDDRR; 0 = sem informação
     * @param minutosDesdeAnuncio minutos desde que a válvula anunciou a versão; {@link #NUNCA_ANUNCIOU} = nunca
     */
    public record Valvula(int no, long build, int minutosDesdeAnuncio) {
        public boolean conhecido() {
            return buildValido(build);
        }

        public String versaoTexto() {
            return formatarBuild(build);
        }

        public Optional<Integer> minutos() {
            return minutosDesdeAnuncio >= NUNCA_ANUNCIOU || !conhecido()
                    ? Optional.empty() : Optional.of(minutosDesdeAnuncio);
        }
    }

    public VersoesFirmware {
        Objects.requireNonNull(horario);
        valvulas = List.copyOf(valvulas);
    }

    public static VersoesFirmware naoSuportado(Instant horario) {
        return new VersoesFirmware(horario, false, 0, 0, List.of());
    }

    /**
     * Monta a partir do bloco lido de 30300 a 30370.
     *
     * @param bloco 71 valores; índice 0 = registrador 30300
     */
    public static VersoesFirmware decodificar(Instant horario, int[] bloco) {
        if (bloco == null || bloco.length < QUANTIDADE_REGISTRADORES) {
            throw new IllegalArgumentException("Bloco de firmware menor que " + QUANTIDADE_REGISTRADORES);
        }
        int versao = bloco[0] & 0xFFFF;
        long ref = juntar(bloco[1], bloco[2]);
        List<Valvula> lista = new ArrayList<>(20);
        for (int no = 1; no <= 20; no++) {
            long build = juntar(bloco[10 + no], bloco[30 + no]);
            int minutos = bloco[50 + no] & 0xFFFF;
            lista.add(new Valvula(no, build, minutos));
        }
        return new VersoesFirmware(horario, true, versao, ref, lista);
    }

    private static long juntar(int aamm, int ddrr) {
        long b = (aamm & 0xFFFFL) * 10_000L + (ddrr & 0xFFFFL);
        return buildValido(b) ? b : 0;
    }

    /** Mesmas regras do firmware (validarEstruturaFwBuild). */
    public static boolean buildValido(long build) {
        if (build <= 0) {
            return false;
        }
        long ano = build / 1_000_000L;
        long mes = (build / 10_000L) % 100;
        long dia = (build / 100L) % 100;
        long rev = build % 100;
        return ano <= 99 && mes >= 1 && mes <= 12 && dia >= 1 && dia <= 31 && rev <= 99;
    }

    /** 26112903 → "26.11.29.03"; inválido → "--.--.--.--". */
    public static String formatarBuild(long build) {
        if (!buildValido(build)) {
            return "--.--.--.--";
        }
        return String.format("%02d.%02d.%02d.%02d",
                build / 1_000_000L, (build / 10_000L) % 100, (build / 100L) % 100, build % 100);
    }

    /** "V3.1" ou "desconhecida". */
    public String versaoMestreTexto() {
        return versaoMestre <= 0 ? "desconhecida" : "V" + (versaoMestre / 10) + "." + (versaoMestre % 10);
    }

    public Optional<Valvula> valvula(int no) {
        return valvulas.stream().filter(v -> v.no() == no).findFirst();
    }

    public Status status(int no) {
        return valvula(no).map(this::status).orElse(Status.SEM_INFORMACAO);
    }

    public Status status(Valvula v) {
        if (!v.conhecido() || buildMaisRecente <= 0) {
            return Status.SEM_INFORMACAO;
        }
        return v.build() >= buildMaisRecente ? Status.ATUALIZADA : Status.DESATUALIZADA;
    }

    /** Contagem por status entre as válvulas 1 a {@code quantidade}. */
    public int contar(Status s, int quantidade) {
        int n = 0;
        for (Valvula v : valvulas) {
            if (v.no() <= quantidade && status(v) == s) {
                n++;
            }
        }
        return n;
    }
}
