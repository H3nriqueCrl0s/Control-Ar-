package br.com.wbm.controlar.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Qualidade de comunicação de uma válvula, como o dashboard web do mestre mostra
 * ({@code /dados_ranking}, porta 8082, modo normal). Não passa pelo Modbus.
 *
 * @param id            número da válvula no mestre
 * @param rssi          média do RSSI direto (dBm)
 * @param snr           média do SNR direto (dB)
 * @param qualidade     qualidade geral 0-100 (negativo = ainda coletando)
 * @param classificacao texto do mestre: MUITO BOA, BOA, RAZOAVEL, RUIM, ..., "----" se offline
 * @param maturidade    offline, aguardando, coletando, preliminar ou consolidado
 * @param rede          por onde a válvula chegou ao mestre, como a coluna "Rede" do dashboard:
 *                      "LoRa", "LoRa(R05)" (repassada pela válvula 5), "Mesh", "LoRa+Mesh" ou "" (nada ainda)
 */
public record SinalValvula(int id, double rssi, double snr, double qualidade, String classificacao,
                           String maturidade, Instant lidoEm, String rede) {

    /** Sem a rede (mestre antigo ou simulador). */
    public SinalValvula(int id, double rssi, double snr, double qualidade, String classificacao,
                        String maturidade, Instant lidoEm) {
        this(id, rssi, snr, qualidade, classificacao, maturidade, lidoEm, "");
    }

    /** A válvula fala com o mestre pela rede Mesh (Wi-Fi), só ou junto com o LoRa? */
    public boolean viaMesh() {
        return rede.contains("Mesh");
    }

    /**
     * Mesma regra do dashboard do mestre: contadores de recepção por LoRa (cLora) e por Mesh (cMesh)
     * e o remetente real do último pacote LoRa (remReal, quando outra válvula repassou).
     */
    static String rede(long cLora, long cMesh, int remReal, int id) {
        if (cLora > 0 && cMesh > 0) {
            return "LoRa+Mesh";
        }
        if (cLora > 0) {
            return remReal > 0 && remReal != id ? String.format(Locale.ROOT, "LoRa(R%02d)", remReal) : "LoRa";
        }
        return cMesh > 0 ? "Mesh" : "";
    }

    public enum Nivel { BOM, MEDIO, RUIM, SEM_DADO }

    private static final Pattern OBJETO = Pattern.compile("\\{[^{}]*\\}");

    /** Lê a lista JSON do dashboard. Campos ausentes viram 0/"" em vez de erro. */
    public static List<SinalValvula> lerJson(String json, Instant agora) {
        List<SinalValvula> lista = new ArrayList<>();
        Matcher m = OBJETO.matcher(json);
        while (m.find()) {
            String o = m.group();
            int id = (int) numero(o, "id");
            if (id <= 0) {
                continue;
            }
            lista.add(new SinalValvula(id, numero(o, "rssi"), numero(o, "snr"), numero(o, "qGeral"),
                    texto(o, "qTxtGeral"), texto(o, "maturidade"), agora,
                    rede((long) numero(o, "cLora"), (long) numero(o, "cMesh"), (int) numero(o, "remReal"), id)));
        }
        return lista;
    }

    public Nivel nivel() {
        String c = classificacao.toUpperCase(Locale.ROOT);
        if ("offline".equals(maturidade) || c.startsWith("--") || c.isBlank()) {
            return Nivel.SEM_DADO;
        }
        if (c.startsWith("MUITO BOA") || c.equals("BOA")) {
            return Nivel.BOM;
        }
        if (c.startsWith("RAZO")) {
            return Nivel.MEDIO;
        }
        if (c.startsWith("AGUARD") || c.startsWith("COLET")) {
            return Nivel.SEM_DADO;
        }
        return Nivel.RUIM;
    }

    /**
     * Texto curto para o card, ex.: "BOA · -92 dBm · SNR 7". RSSI/SNR são só do LoRa direto: numa válvula
     * só Mesh o mestre manda 0 e o texto mostra "BOA · via Mesh".
     */
    public String resumo() {
        if ("offline".equals(maturidade)) {
            return "sem comunicação";
        }
        String c = switch (classificacao.toUpperCase(Locale.ROOT)) {
            case "RAZOAVEL" -> "RAZOÁVEL";
            case "COLET." -> "coletando";
            case "AGUARDANDO" -> "aguardando";
            default -> classificacao;
        };
        String via = rede.isEmpty() || rede.equals("LoRa") ? "" : " · via " + rede;
        if (rssi == 0 && snr == 0) {
            return c + via;
        }
        return String.format(Locale.ROOT, "%s · %.0f dBm · SNR %.0f", c, rssi, snr) + via;
    }

    private static double numero(String o, String campo) {
        Matcher m = Pattern.compile("\"" + campo + "\"\\s*:\\s*(-?[0-9.]+|nan|inf|-inf)").matcher(o);
        if (!m.find()) {
            return 0;
        }
        try {
            return Double.parseDouble(m.group(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String texto(String o, String campo) {
        Matcher m = Pattern.compile("\"" + campo + "\"\\s*:\\s*\"([^\"]*)\"").matcher(o);
        return m.find() ? m.group(1) : "";
    }
}
