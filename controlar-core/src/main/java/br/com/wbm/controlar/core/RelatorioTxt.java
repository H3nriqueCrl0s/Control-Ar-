package br.com.wbm.controlar.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeSet;

/** Monta o texto do relatório de uma válvula (ERS 5.3, RF22). */
public final class RelatorioTxt {
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final DateTimeFormatter NOME_ARQUIVO = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** Dados que não vêm do ciclo: identificação do app e da comunicação. */
    public record Contexto(String versaoApp, int mestreId, String configuracaoSerial, String versaoMapa, ZoneId fuso) {
        public Contexto {
            Objects.requireNonNull(versaoApp);
            Objects.requireNonNull(configuracaoSerial);
            Objects.requireNonNull(versaoMapa);
            Objects.requireNonNull(fuso);
        }
    }

    private RelatorioTxt() {
    }

    /** NS0042_20261201_143005.txt (data e hora do início do ciclo). */
    public static String nomeArquivo(NumeroSerie ns, Instant inicio, ZoneId fuso) {
        return "NS" + ns.valor() + "_" + NOME_ARQUIVO.withZone(fuso).format(inicio) + ".txt";
    }

    public static String gerar(RegistroCiclo ciclo, int no, Contexto ctx) {
        NumeroSerie ns = ciclo.configuracao().series().get(no);
        if (ns == null) {
            throw new IllegalArgumentException("Válvula " + no + " não faz parte do ciclo");
        }
        DateTimeFormatter dh = DATA_HORA.withZone(ctx.fuso());
        List<RegistroCiclo.Linha> linhas = ciclo.linhas(no);
        List<String> pendencias = ciclo.pendencias(no);
        Instant fim = ciclo.fim().orElse(null);

        StringBuilder t = new StringBuilder(256 + 64 * linhas.size());
        t.append("CONTROLAR MONITOR - RELATORIO DE MONITORAMENTO\n");
        campo(t, "Versao do app", ctx.versaoApp());
        campo(t, "N de serie", ns.valor());
        campo(t, "Valvula (no)", String.valueOf(no));
        campo(t, "Mestre (ID)", String.valueOf(ctx.mestreId()));
        campo(t, "Operador", ciclo.configuracao().operador());
        campo(t, "Inicio / fim", dh.format(ciclo.inicio()) + " / " + (fim == null ? "-" : dh.format(fim)));
        campo(t, "Duracao planejada", ciclo.configuracao().duracao().map(RelatorioTxt::duracao).orElse("ate o operador encerrar"));
        campo(t, "Serial", ctx.configuracaoSerial());
        campo(t, "Mapa registradores", ctx.versaoMapa());
        campo(t, "Firmware mestre", firmwareMestre(ciclo));
        campo(t, "Firmware valvula", firmwareValvula(ciclo, no));
        campo(t, "Situacao", pendencias.isEmpty() ? "COMPLETO" : "INCOMPLETO (" + String.join("; ", pendencias) + ")");
        t.append('\n');
        t.append(String.format(Locale.ROOT, "%-10s %-8s %8s %7s %4s %7s %8s %s\n",
                "DATA", "HORA", "SETPOINT", "POSICAO", "ERRO", "TEMP(C)", "RESP(ms)", "RESULTADO"));
        for (RegistroCiclo.Linha l : linhas) {
            String[] quando = dh.format(l.horario()).split(" ");
            if (l.leitura().isPresent()) {
                LeituraValvula v = l.leitura().get();
                t.append(String.format(Locale.ROOT, "%-10s %-8s %8s %7d %4d %7d %8d %s\n",
                        quando[0], quando[1], v.emStandby() ? "STANDBY" : String.valueOf(v.setpoint()),
                        v.posicao(), v.erro(), v.temperatura(), l.tempoRespostaMs(),
                        v.naoCadastrada() ? "NAO CADASTRADA NO MESTRE" : "OK"));
            } else {
                t.append(String.format(Locale.ROOT, "%-10s %-8s %8s %7s %4s %7s %8s %s\n",
                        quando[0], quando[1], "-", "-", "-", "-", "-", l.resultado().rotulo()));
            }
        }
        t.append('\n').append("RESUMO\n");
        long ok = linhas.stream().filter(l -> l.leitura().isPresent()).count();
        campo(t, "Leituras ok / total", ok + " / " + linhas.size());
        IntSummaryStatistics pos = linhas.stream().flatMap(l -> l.leitura().stream()).mapToInt(LeituraValvula::posicao).summaryStatistics();
        IntSummaryStatistics temp = linhas.stream().flatMap(l -> l.leitura().stream()).mapToInt(LeituraValvula::temperatura).summaryStatistics();
        campo(t, "Posicao min / max", ok == 0 ? "-" : pos.getMin() + " / " + pos.getMax());
        campo(t, "Temp min / max", ok == 0 ? "-" : temp.getMin() + " / " + temp.getMax());
        TreeSet<Integer> erros = new TreeSet<>();
        linhas.stream().flatMap(l -> l.leitura().stream()).filter(v -> v.erro() != 0).forEach(v -> erros.add(v.erro()));
        campo(t, "Erros observados", erros.isEmpty() ? "nenhum"
                : String.join("; ", erros.stream().map(e -> e + " " + CodigosErro.descrever(e)).toList()));
        long falhas = linhas.size() - ok;
        campo(t, "Falhas de leitura", falhas == 0 ? "nenhuma" : falhas + " (sem resposta ou resposta invalida do mestre)");
        List<RegistroCiclo.Comando> comandos = ciclo.comandos(no);
        campo(t, "Setpoints enviados", comandos.isEmpty() ? "nenhum" : String.valueOf(comandos.size()));
        if (!comandos.isEmpty()) {
            t.append('\n').append("SETPOINTS ENVIADOS PELO APP (operador ").append(ciclo.configuracao().operador()).append(")\n");
            for (RegistroCiclo.Comando c : comandos) {
                t.append(String.format(Locale.ROOT, "%s  %-22s %s\n", dh.format(c.horario()),
                        ComandoSetpoint.descrever(c.valor()), c.sucesso() ? "OK (mestre recebeu)" : "FALHOU: " + c.detalhe()));
            }
        }
        return t.toString();
    }

    static String firmwareMestre(RegistroCiclo ciclo) {
        VersoesFirmware f = ciclo.firmwareFinal().orElse(null);
        if (f == null) {
            return "nao lido";
        }
        if (!f.suportado()) {
            return "nao informado pelo mestre";
        }
        return f.versaoMestre() <= 0 ? "desconhecida" : f.versaoMestreTexto();
    }

    /** "26.11.29.03 (ATUALIZADA)" ou, se mudou no ciclo, "26.10.15.01 -> 26.11.29.03 (ATUALIZADA)". */
    static String firmwareValvula(RegistroCiclo ciclo, int no) {
        VersoesFirmware f = ciclo.firmwareFinal().orElse(null);
        if (f == null) {
            return "nao lido";
        }
        if (!f.suportado()) {
            return "nao informado pelo mestre";
        }
        VersoesFirmware.Valvula v = f.valvula(no).orElse(null);
        if (v == null || !v.conhecido()) {
            return "sem informacao";
        }
        String texto = v.versaoTexto();
        VersoesFirmware i = ciclo.firmwareInicial().orElse(null);
        if (i != null && i.suportado()) {
            VersoesFirmware.Valvula vi = i.valvula(no).orElse(null);
            if (vi != null && vi.conhecido() && vi.build() != v.build()) {
                texto = vi.versaoTexto() + " -> " + texto;
            }
        }
        String status = switch (f.status(v)) {
            case ATUALIZADA -> "ATUALIZADA";
            case DESATUALIZADA -> "DESATUALIZADA, mais recente " + VersoesFirmware.formatarBuild(f.buildMaisRecente());
            case SEM_INFORMACAO -> "SEM INFORMACAO";
        };
        return texto + " (" + status + ")";
    }

    private static void campo(StringBuilder t, String nome, String valor) {
        t.append(String.format(Locale.ROOT, "%-19s: %s\n", nome, valor));
    }

    private static String duracao(java.time.Duration d) {
        long seg = d.toSeconds();
        if (seg % 3600 == 0) {
            return seg / 3600 + " h";
        }
        return seg % 60 == 0 ? seg / 60 + " min" : seg + " s";
    }
}
