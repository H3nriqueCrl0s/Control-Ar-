package br.com.wbm.controlar.core;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Lê o mestre numa thread própria, em intervalos fixos, e avisa o ouvinte.
 * A interface nunca espera a serial (ERS RNF02). Reconecta sozinho quando a porta cai (RF24, RNF04).
 *
 * <p>Os avisos chegam na thread de leitura: quem atualiza tela deve repassar
 * para a thread da interface (no JavaFX, {@code Platform.runLater}).
 */
public final class ServicoLeitura implements AutoCloseable {

    public interface Ouvinte {
        void aoLerVarredura(Varredura varredura);

        void aoMudarEstado(EstadoConexao estado, String detalhe);

        /** Versões de firmware lidas do mestre (logo após conectar e depois a cada minuto). */
        default void aoLerFirmware(VersoesFirmware versoes) {
        }
    }

    private static final System.Logger LOG = System.getLogger(ServicoLeitura.class.getName());
    /** Versões mudam raramente: basta ler uma vez por minuto. */
    static final Duration INTERVALO_FIRMWARE = Duration.ofMinutes(1);
    /**
     * Mestre que não responde N vezes seguidas passa a ser perguntado só de tempos em tempos. Assim, com vários
     * mestres na mesma porta, um mestre desligado não fica segurando o barramento com timeouts e os outros
     * continuam sendo lidos no ritmo normal.
     */
    static final int LIMITE_SEM_RESPOSTA = 3;
    static final Duration ESPERA_SEM_RESPOSTA = Duration.ofSeconds(10);
    /**
     * Pausa curta tolerada. O mestre mesh (placa V2) para de responder o Modbus por 1 a 6 s a cada 20-35 s
     * enquanto cuida da rede mesh, e volta sozinho. Um timeout dentro desse tempo, contado da última leitura
     * boa, não vira falha na tela nem no relatório: os cards ficam com a última leitura. Passou disso, a
     * falha aparece normalmente.
     */
    static final Duration CARENCIA_PAUSA = Duration.ofSeconds(10);

    private final FonteDeDados fonte;
    private final int quantidade;
    private final Duration intervalo;
    private final Ouvinte ouvinte;
    private final Clock relogio;
    private ScheduledExecutorService executor;
    private volatile EstadoConexao estado = EstadoConexao.DESCONECTADO;
    private java.time.Instant proximaLeituraFirmware = java.time.Instant.MIN;
    private int semRespostaSeguidas;
    private java.time.Instant esperarAte = java.time.Instant.MIN;
    private java.time.Instant ultimaLeituraBoa;
    private java.time.Instant inicioPausa;
    private long pausasToleradas;

    public ServicoLeitura(FonteDeDados fonte, int quantidade, Duration intervalo, Ouvinte ouvinte) {
        this(fonte, quantidade, intervalo, ouvinte, Clock.systemDefaultZone());
    }

    ServicoLeitura(FonteDeDados fonte, int quantidade, Duration intervalo, Ouvinte ouvinte, Clock relogio) {
        this.fonte = Objects.requireNonNull(fonte);
        this.ouvinte = Objects.requireNonNull(ouvinte);
        this.intervalo = Objects.requireNonNull(intervalo);
        this.relogio = Objects.requireNonNull(relogio);
        if (quantidade < 1 || quantidade > 20) {
            throw new IllegalArgumentException("Quantidade de válvulas deve estar entre 1 e 20");
        }
        this.quantidade = quantidade;
    }

    public synchronized void iniciar() {
        if (executor != null) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "leitura-mestre");
            t.setDaemon(true);
            return t;
        });
        mudarEstado(EstadoConexao.CONECTANDO, fonte.descricao());
        executor.scheduleWithFixedDelay(this::passo, 0, Math.max(1, intervalo.toMillis()), TimeUnit.MILLISECONDS);
    }

    public synchronized void parar() {
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        executor = null;
        fonte.desconectar();
        mudarEstado(EstadoConexao.DESCONECTADO, "");
    }

    /**
     * Envia um setpoint pela mesma thread da leitura, entre duas varreduras, para nunca
     * disputar a porta serial. O resultado chega na thread de leitura.
     */
    public synchronized CompletableFuture<Void> enviarSetpoint(int valvula, int valor) {
        ComandoSetpoint.validar(valvula, valor);
        CompletableFuture<Void> resultado = new CompletableFuture<>();
        if (executor == null) {
            resultado.completeExceptionally(new IllegalStateException("Não conectado ao mestre"));
            return resultado;
        }
        executor.execute(() -> {
            try {
                if (!fonte.conectado()) {
                    throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Não conectado ao mestre");
                }
                fonte.escreverSetpoint(valvula, valor);
                LOG.log(System.Logger.Level.INFO, "Setpoint {0} enviado para a válvula {1}",
                        ComandoSetpoint.descrever(valor), valvula);
                resultado.complete(null);
            } catch (FalhaComunicacao | RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Falha ao enviar setpoint para a válvula " + valvula, e);
                resultado.completeExceptionally(e);
            }
        });
        return resultado;
    }

    public EstadoConexao estado() {
        return estado;
    }

    /** Quantas pausas curtas do mestre foram toleradas sem mostrar falha desde que conectou. */
    public long pausasToleradas() {
        return pausasToleradas;
    }

    /** Um passo do ciclo: conecta se preciso, senão lê. Visível para testes. */
    void passo() {
        if (relogio.instant().isBefore(esperarAte)) {
            return; // mestre sem resposta: deixa a porta livre para os outros por um tempo
        }
        try {
            if (!fonte.conectado()) {
                conectar();
                return;
            }
            ler();
        } catch (RuntimeException e) {
            // Nunca deixar uma exceção matar o agendamento.
            LOG.log(System.Logger.Level.ERROR, "Erro inesperado na leitura", e);
        }
    }

    private void conectar() {
        try {
            fonte.conectar();
            semRespostaSeguidas = 0;
            ultimaLeituraBoa = null; // depois de (re)conectar, a primeira falha aparece na hora
            inicioPausa = null;
            mudarEstado(EstadoConexao.CONECTADO, fonte.descricao());
            proximaLeituraFirmware = java.time.Instant.MIN;
            ler();
        } catch (FalhaComunicacao f) {
            fonte.desconectar();
            contarResposta(f.tipo());
            mudarEstado(EstadoConexao.RECONECTANDO, f.getMessage());
        }
    }

    /** Conta falhas seguidas sem resposta; ao passar do limite, espera um pouco antes de perguntar de novo. */
    private void contarResposta(ResultadoLeitura tipo) {
        if (tipo != ResultadoLeitura.TIMEOUT) {
            semRespostaSeguidas = 0;
            return;
        }
        semRespostaSeguidas++;
        if (semRespostaSeguidas >= LIMITE_SEM_RESPOSTA) {
            esperarAte = relogio.instant().plus(ESPERA_SEM_RESPOSTA);
            LOG.log(System.Logger.Level.INFO, "{0}: sem resposta {1} vezes seguidas, próxima tentativa em {2} s",
                    fonte.descricao(), semRespostaSeguidas, ESPERA_SEM_RESPOSTA.toSeconds());
        }
    }

    private void ler() {
        long inicio = System.nanoTime();
        Varredura v;
        try {
            v = fonte.lerVarredura(quantidade);
        } catch (FalhaComunicacao f) {
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            v = Varredura.falha(relogio.instant(), ms, f);
            contarResposta(f.tipo());
            if (f.tipo().exigeReconexao()) {
                fonte.desconectar();
                mudarEstado(EstadoConexao.RECONECTANDO, f.getMessage());
            } else if (dentroDaCarencia(f.tipo())) {
                return; // pausa curta do mestre: tela continua com a última leitura boa
            }
        }
        if (v.sucesso()) {
            semRespostaSeguidas = 0;
            if (inicioPausa != null) {
                pausasToleradas++;
                LOG.log(System.Logger.Level.INFO, "{0}: mestre voltou após pausa de {1} ms (tolerada)",
                        fonte.descricao(), Duration.between(inicioPausa, relogio.instant()).toMillis());
                inicioPausa = null;
            }
            ultimaLeituraBoa = relogio.instant();
        } else {
            inicioPausa = null;
        }
        ouvinte.aoLerVarredura(v);
        if (v.sucesso()) {
            lerFirmwareSeDevido();
        }
    }

    /** Timeout antes de passar {@link #CARENCIA_PAUSA} da última leitura boa? */
    private boolean dentroDaCarencia(ResultadoLeitura tipo) {
        if (tipo != ResultadoLeitura.TIMEOUT || ultimaLeituraBoa == null) {
            return false;
        }
        java.time.Instant agora = relogio.instant();
        if (Duration.between(ultimaLeituraBoa, agora).compareTo(CARENCIA_PAUSA) >= 0) {
            return false;
        }
        if (inicioPausa == null) {
            inicioPausa = agora;
        }
        return true;
    }

    private void lerFirmwareSeDevido() {
        java.time.Instant agora = relogio.instant();
        if (agora.isBefore(proximaLeituraFirmware) || !fonte.conectado()) {
            return;
        }
        proximaLeituraFirmware = agora.plus(INTERVALO_FIRMWARE);
        try {
            ouvinte.aoLerFirmware(fonte.lerFirmware());
        } catch (FalhaComunicacao f) {
            // Não derruba o ciclo: tenta de novo no próximo minuto.
            LOG.log(System.Logger.Level.WARNING, "Falha ao ler versões de firmware: {0}", f.getMessage());
            if (f.tipo().exigeReconexao()) {
                fonte.desconectar();
                mudarEstado(EstadoConexao.RECONECTANDO, f.getMessage());
            }
        }
    }

    private void mudarEstado(EstadoConexao novo, String detalhe) {
        estado = novo;
        ouvinte.aoMudarEstado(novo, detalhe);
    }

    @Override
    public void close() {
        parar();
    }
}
