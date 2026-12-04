package br.com.wbm.controlar.core;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Guarda todas as varreduras de um ciclo, com data, hora, tempo de resposta e resultado
 * (ERS RF20, RF21). Seguro para uso entre a thread de leitura e a da tela.
 */
public final class RegistroCiclo {

    /** Como o ciclo terminou. */
    public enum MotivoFim {
        DURACAO_ATINGIDA("duração planejada atingida"),
        ENCERRADO_PELO_OPERADOR("encerrado pelo operador"),
        CONEXAO_ENCERRADA("conexão com o mestre encerrada");

        private final String texto;

        MotivoFim(String texto) {
            this.texto = texto;
        }

        public String texto() {
            return texto;
        }
    }

    /** Uma linha do relatório de uma válvula: leitura boa ou falha do mestre naquele horário. */
    public record Linha(Instant horario, long tempoRespostaMs, ResultadoLeitura resultado,
                        Optional<LeituraValvula> leitura) {
    }

    /** Setpoint enviado pelo app durante o ciclo. */
    public record Comando(Instant horario, int valvula, int valor, boolean sucesso, String detalhe) {
    }

    private final List<Comando> comandos = new ArrayList<>();
    private final ConfiguracaoCiclo configuracao;
    private final Instant inicio;
    private final List<Varredura> varreduras = new ArrayList<>();
    private Instant fim;
    private MotivoFim motivo;
    private VersoesFirmware firmwareInicial;
    private VersoesFirmware firmwareFinal;

    public RegistroCiclo(ConfiguracaoCiclo configuracao, Instant inicio) {
        this.configuracao = Objects.requireNonNull(configuracao);
        this.inicio = Objects.requireNonNull(inicio);
    }

    public ConfiguracaoCiclo configuracao() {
        return configuracao;
    }

    public Instant inicio() {
        return inicio;
    }

    /** Guarda uma varredura. Ignora as que chegam depois do fim. */
    public synchronized void registrar(Varredura v) {
        if (fim == null) {
            varreduras.add(v);
        }
    }

    /** Guarda um setpoint enviado. Ignora os que chegam depois do fim. */
    public synchronized void registrarComando(Comando c) {
        if (fim == null) {
            comandos.add(Objects.requireNonNull(c));
        }
    }

    /**
     * Guarda as versões de firmware lidas do mestre. Fica a primeira e a última do ciclo,
     * para o relatório mostrar se a versão mudou. Ignora as que chegam depois do fim.
     */
    public synchronized void registrarFirmware(VersoesFirmware v) {
        if (fim != null || v == null) {
            return;
        }
        if (firmwareInicial == null) {
            firmwareInicial = v;
        }
        firmwareFinal = v;
    }

    /** Primeira versão de firmware lida no ciclo. */
    public synchronized Optional<VersoesFirmware> firmwareInicial() {
        return Optional.ofNullable(firmwareInicial);
    }

    /** Última versão de firmware lida no ciclo. */
    public synchronized Optional<VersoesFirmware> firmwareFinal() {
        return Optional.ofNullable(firmwareFinal);
    }

    /** Setpoints enviados para uma válvula, em ordem. */
    public synchronized List<Comando> comandos(int no) {
        return comandos.stream().filter(c -> c.valvula() == no).toList();
    }

    /** Encerra o ciclo; chamadas seguintes não mudam nada. */
    public synchronized void finalizar(Instant quando, MotivoFim porque) {
        if (fim == null) {
            fim = Objects.requireNonNull(quando);
            motivo = Objects.requireNonNull(porque);
        }
    }

    public synchronized boolean finalizado() {
        return fim != null;
    }

    public synchronized Optional<Instant> fim() {
        return Optional.ofNullable(fim);
    }

    public synchronized Optional<MotivoFim> motivo() {
        return Optional.ofNullable(motivo);
    }

    /** Se a duração planejada já passou em {@code agora}. */
    public boolean duracaoAtingida(Instant agora) {
        return configuracao.duracao().map(d -> !agora.isBefore(inicio.plus(d))).orElse(false);
    }

    public Duration decorrido(Instant agora) {
        return Duration.between(inicio, fim().orElse(agora));
    }

    public synchronized int totalVarreduras() {
        return varreduras.size();
    }

    /** Linhas de uma válvula, em ordem de horário. */
    public synchronized List<Linha> linhas(int no) {
        List<Linha> lista = new ArrayList<>(varreduras.size());
        for (Varredura v : varreduras) {
            if (v.sucesso()) {
                v.valvula(no).ifPresent(l -> lista.add(
                        new Linha(v.horario(), v.tempoRespostaMs(), ResultadoLeitura.OK, Optional.of(l))));
            } else {
                lista.add(new Linha(v.horario(), v.tempoRespostaMs(), v.resultado(), Optional.empty()));
            }
        }
        return lista;
    }

    /**
     * Motivos para o relatório de uma válvula sair INCOMPLETO; vazio = COMPLETO.
     * Incompleto quando o ciclo parou antes da duração planejada ou a válvula não teve leitura válida.
     */
    public synchronized List<String> pendencias(int no) {
        List<String> lista = new ArrayList<>();
        if (fim == null) {
            lista.add("ciclo ainda em andamento");
        } else if (configuracao.duracao().isPresent() && motivo != MotivoFim.DURACAO_ATINGIDA) {
            lista.add(motivo.texto() + " antes da duração planejada");
        }
        boolean algumaValida = linhas(no).stream().anyMatch(l -> l.leitura().isPresent());
        if (!algumaValida) {
            lista.add("nenhuma leitura válida da válvula");
        }
        return lista;
    }
}
