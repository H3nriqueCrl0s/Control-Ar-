package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ArquivoFirmware;
import br.com.wbm.controlar.core.InfoValvulaWifi;
import br.com.wbm.controlar.core.SinalValvula;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Faz a atualização completa de uma válvula em modo setup: acha a rede VALVULA_n, entra nela, acha a
 * página de atualização, envia o .bin e devolve o PC para a rede de antes (mesmo se der erro).
 */
public final class AtualizadorValvula {

    public interface Ouvinte {
        void etapa(String texto);

        void progresso(double fracao);
    }

    /** Envio do arquivo; trocável nos testes e no modo simulado. */
    public interface Envio {
        Optional<URI> localizar(Duration limite);

        /** IP do PC na rede da válvula; vazio enquanto o Windows ainda não recebeu um. */
        default Optional<String> ipDoPc() {
            return Optional.of("?");
        }

        /** Detalhe das últimas tentativas de achar a página, para a mensagem de erro. */
        default String falhas() {
            return "";
        }

        /** Lê ciclos e versão do relatório da válvula. */
        Optional<InfoValvulaWifi> lerInfo(int valvula, Duration limite) throws IOException;

        /** IP do PC na rede Wi-Fi do mestre (10.x.y.z); vazio enquanto não recebeu. */
        default Optional<String> ipDoPcNoMestre() {
            return Optional.of("?");
        }

        /** Lê o sinal de todas as válvulas no dashboard do mestre. */
        default java.util.List<SinalValvula> lerSinal(Duration limite) throws IOException {
            throw new IOException("Leitura de sinal não disponível.");
        }

        /** Lê o sinal na página do mestre em modo setup (rede CONTROLADOR_&lt;id&gt;, 192.168.4.1). */
        default java.util.List<SinalValvula> lerSinalSetup(Duration limite) throws IOException {
            return lerSinal(limite);
        }

        /** Versão do firmware do mestre (cabeçalho do TXT dele); vazio se não deu para ler. */
        default Optional<String> lerVersaoMestre(boolean modoSetup, Duration limite) {
            return Optional.empty();
        }

        /** Manda o mestre (em modo setup) ativar ou retirar o modo setup de todas as válvulas. */
        default Optional<Boolean> comandarSetup(boolean ativar, Duration limite) throws IOException {
            throw new IOException("Comando de modo setup não disponível.");
        }

        /** Manda a válvula (com o PC na rede dela) sair do modo setup e reiniciar em operação. */
        default SaidaSetupValvula.Resultado sairDoSetup(Duration limite) throws IOException {
            throw new IOException("Comando de sair do modo setup não disponível.");
        }

        EnvioFirmware.Resultado enviar(URI base, ArquivoFirmware arquivo, Ouvinte ouvinte, AtomicBoolean cancelado)
                throws IOException;
    }

    public static final Envio ENVIO_REAL = new Envio() {
        @Override
        public Optional<URI> localizar(Duration limite) {
            return EnvioFirmware.localizar(EnvioFirmware.ENDERECOS, EnvioFirmware.PORTA, limite);
        }

        @Override
        public Optional<String> ipDoPc() {
            return EnvioFirmware.ipDoPcNaRedeDaValvula();
        }

        @Override
        public String falhas() {
            return EnvioFirmware.ultimasFalhas();
        }

        @Override
        public Optional<InfoValvulaWifi> lerInfo(int valvula, Duration limite) throws IOException {
            return LeitorRelatorioValvula.ler(valvula, EnvioFirmware.ENDERECOS, LeitorRelatorioValvula.PORTA, limite);
        }

        @Override
        public Optional<String> ipDoPcNoMestre() {
            java.util.List<String> c = LeitorDashboardMestre.candidatos();
            return c.isEmpty() ? Optional.empty() : Optional.of(c.getFirst().replaceAll("\\.1$", ".x"));
        }

        @Override
        public java.util.List<SinalValvula> lerSinal(Duration limite) throws IOException {
            return LeitorDashboardMestre.ler(LeitorDashboardMestre.candidatos(), LeitorDashboardMestre.PORTA, limite);
        }

        @Override
        public java.util.List<SinalValvula> lerSinalSetup(Duration limite) throws IOException {
            return LeitorDashboardMestre.lerSetup(EnvioFirmware.ENDERECOS, limite);
        }

        @Override
        public Optional<String> lerVersaoMestre(boolean modoSetup, Duration limite) {
            return LeitorDashboardMestre.lerVersao(modoSetup ? EnvioFirmware.ENDERECOS : LeitorDashboardMestre.candidatos(),
                    modoSetup, limite);
        }

        @Override
        public Optional<Boolean> comandarSetup(boolean ativar, Duration limite) throws IOException {
            return ComandoSetupMestre.enviar(ativar, EnvioFirmware.ENDERECOS, limite);
        }

        @Override
        public SaidaSetupValvula.Resultado sairDoSetup(Duration limite) throws IOException {
            return SaidaSetupValvula.sair(EnvioFirmware.ENDERECOS, limite);
        }

        @Override
        public EnvioFirmware.Resultado enviar(URI base, ArquivoFirmware arquivo, Ouvinte o, AtomicBoolean cancelado)
                throws IOException {
            return EnvioFirmware.enviar(base, arquivo, o::progresso, cancelado::get);
        }
    };

    private final RedeWifi wifi;
    private final Envio envio;
    private final Duration esperaRede;
    private final AtomicBoolean cancelado = new AtomicBoolean();

    public AtualizadorValvula(RedeWifi wifi, Envio envio, Duration esperaRede) {
        this.wifi = wifi;
        this.envio = envio;
        this.esperaRede = esperaRede;
    }

    public static String ssid(int valvula) {
        return "VALVULA_" + valvula;
    }

    public void cancelar() {
        cancelado.set(true);
    }

    /** A rede da válvula aparece para o PC? */
    public boolean redeVisivel(int valvula) throws IOException {
        return wifi.redesVisiveis().contains(ssid(valvula));
    }

    /** Ação feita com o PC já na rede da válvula e com IP; recebe o IP do PC. */
    private interface NaRede<T> {
        T executar(String ipDoPc) throws IOException, InterruptedException;
    }

    public EnvioFirmware.Resultado atualizar(int valvula, ArquivoFirmware arquivo, String senha, Ouvinte o)
            throws IOException, InterruptedException {
        if (!arquivo.valido()) {
            throw new IOException(arquivo.problemas().getFirst());
        }
        return naRedeDaValvula(valvula, senha, o, ip -> {
            String ssid = ssid(valvula);
            o.etapa("Procurando a página de atualização da válvula (PC com IP " + ip + ")…");
            Optional<URI> base = Optional.empty();
            Instant limitePagina = Instant.now().plus(esperaRede.multipliedBy(2));
            while (base.isEmpty()) {
                parouSeCancelado();
                base = envio.localizar(Duration.ofSeconds(4));
                if (base.isEmpty()) {
                    if (Instant.now().isAfter(limitePagina)) {
                        String f = envio.falhas();
                        throw new IOException("O PC entrou na rede " + ssid + " (IP " + ip
                                + "), mas a página de atualização não respondeu"
                                + (f.isBlank() ? "." : " (" + f + ")."));
                    }
                    Thread.sleep(1000);
                }
            }
            o.etapa("Enviando " + arquivo.nome() + "…");
            EnvioFirmware.Resultado r = envio.enviar(base.get(), arquivo, o, cancelado);
            o.etapa(r.mensagem());
            return r;
        });
    }

    /** Lê da válvula em modo setup o contador de ciclos e a versão do firmware. */
    public InfoValvulaWifi lerInfo(int valvula, String senha, Ouvinte o) throws IOException, InterruptedException {
        return naRedeDaValvula(valvula, senha, o, ip -> {
            o.etapa("Lendo os ciclos da válvula " + valvula + " (PC com IP " + ip + ")…");
            Instant limite = Instant.now().plus(esperaRede.multipliedBy(2));
            String ultimoErro = "";
            while (true) {
                parouSeCancelado();
                try {
                    Optional<InfoValvulaWifi> info = envio.lerInfo(valvula, Duration.ofSeconds(4));
                    if (info.isPresent()) {
                        o.progresso(1.0);
                        return info.get();
                    }
                    ultimoErro = "o relatório da válvula não tem a linha CICLOS TOTAIS";
                } catch (IOException e) {
                    ultimoErro = e.getMessage();
                }
                if (Instant.now().isAfter(limite)) {
                    throw new IOException("O PC entrou na rede " + ssid(valvula) + " (IP " + ip
                            + "), mas não consegui ler os ciclos: " + ultimoErro);
                }
                Thread.sleep(1000);
            }
        });
    }

    /**
     * Resultado de "sair do modo setup": o que a válvula respondeu e se dá para ter certeza de que ela
     * reiniciou (respondeu "REINICIALIZANDO" ou o PC caiu da rede dela logo depois).
     */
    public record SaidaSetup(SaidaSetupValvula.Resultado resultado, boolean confirmado) {
        public boolean aceito() {
            return resultado != SaidaSetupValvula.Resultado.MOTOR_EM_MOVIMENTO;
        }
    }

    /**
     * Entra na rede da válvula em modo setup e faz o mesmo que "Sair" → "SIM, INICIAR VÁLVULA" na página
     * dela: a válvula grava o modo operação e reinicia. Depois espera o PC cair da rede VALVULA_n (sinal de
     * que ela reiniciou) e volta para a rede de antes.
     */
    public SaidaSetup sairDoSetup(int valvula, String senha, Ouvinte o) throws IOException, InterruptedException {
        String ssid = ssid(valvula);
        return naRedeDaValvula(valvula, senha, o, ip -> {
            o.etapa("Mandando a válvula " + valvula + " sair do modo setup (PC com IP " + ip + ")…");
            Instant limite = Instant.now().plus(esperaRede);
            SaidaSetupValvula.Resultado r;
            while (true) {
                parouSeCancelado();
                try {
                    r = envio.sairDoSetup(Duration.ofSeconds(5));
                    break;
                } catch (IOException e) {
                    if (Instant.now().isAfter(limite)) {
                        throw new IOException("O PC entrou na rede " + ssid + " (IP " + ip
                                + "), mas a página da válvula não respondeu: " + e.getMessage());
                    }
                    Thread.sleep(1500);
                }
            }
            if (r != SaidaSetupValvula.Resultado.CONEXAO_CAIU) {
                // REINICIANDO já é a confirmação da válvula; MOTOR_EM_MOVIMENTO não muda nada.
                o.progresso(1.0);
                return new SaidaSetup(r, r == SaidaSetupValvula.Resultado.REINICIANDO);
            }
            o.etapa("Válvula " + valvula + " reiniciando; conferindo se a rede " + ssid + " saiu do ar…");
            Instant fim = Instant.now().plus(esperaRede.compareTo(Duration.ofSeconds(20)) < 0 ? esperaRede : Duration.ofSeconds(20));
            boolean caiu = false;
            while (Instant.now().isBefore(fim)) {
                try {
                    if (wifi.redeAtual().filter(ssid::equals).isEmpty()) {
                        caiu = true;
                        break;
                    }
                } catch (IOException ignorada) { }
                Thread.sleep(1000);
            }
            o.progresso(1.0);
            return new SaidaSetup(r, caiu);
        });
    }

    /**
     * Acha a rede VALVULA_n, entra nela, espera o IP, roda a ação e devolve o PC para a rede de antes
     * (mesmo se der erro).
     */
    private <T> T naRedeDaValvula(int valvula, String senha, Ouvinte o, NaRede<T> acao)
            throws IOException, InterruptedException {
        return naRede(ssid(valvula), () -> "Confira se a válvula " + valvula + " está em modo setup e se o PC está perto dela.",
                "da válvula (nenhum endereço 192.168.4.x)", envio::ipDoPc, senha, o, acao);
    }

    /**
     * Lê o sinal de todas as válvulas no mestre. No modo normal usa o dashboard da rede ControlAr_M&lt;id&gt;;
     * se só a rede do modo setup (CONTROLADOR_&lt;id&gt;) estiver no ar, lê a mesma tabela na página de setup.
     */
    public java.util.List<SinalValvula> lerSinal(int idMestre, String senha, Ouvinte o)
            throws IOException, InterruptedException {
        return lerMestre(idMestre, senha, o).sinais();
    }

    /** O que o app lê no Wi-Fi do mestre: sinal das válvulas e versão do firmware dele. */
    public record LeituraMestre(java.util.List<SinalValvula> sinais, Optional<String> versao, boolean modoSetup) {
    }

    /** Lê o sinal das válvulas e, na mesma visita à rede do mestre, a versão do firmware dele. */
    public LeituraMestre lerMestre(int idMestre, String senha, Ouvinte o)
            throws IOException, InterruptedException {
        String normal = LeitorDashboardMestre.ssid(idMestre);
        String setup = LeitorDashboardMestre.ssidSetup(idMestre);
        cancelado.set(false);
        o.etapa("Procurando a rede do mestre " + idMestre + "…");
        Instant fim = Instant.now().plus(esperaRede);
        boolean modoSetup;
        while (true) {
            parouSeCancelado();
            java.util.List<String> vis = wifi.redesVisiveis();
            if (vis.contains(normal)) {
                modoSetup = false;
                break;
            }
            if (vis.contains(setup)) {
                modoSetup = true;
                break;
            }
            if (Instant.now().isAfter(fim)) {
                throw new IOException("Nem a rede " + normal + " (modo normal) nem a " + setup
                        + " (modo setup) apareceram. Confira o Device ID, se o mestre " + idMestre
                        + " está ligado e se o PC está perto dele.");
            }
            Thread.sleep(1500);
        }
        String ssid = modoSetup ? setup : normal;
        java.util.function.Supplier<Optional<String>> ipDoPc = modoSetup ? envio::ipDoPc : envio::ipDoPcNoMestre;
        String deQuem = modoSetup ? "do mestre (nenhum endereço 192.168.4.x)" : "do mestre";
        return naRede(ssid, () -> "Confira se o mestre " + idMestre + " está ligado e se o PC está perto dele.",
                deQuem, ipDoPc, senha, o, ip -> {
                    o.etapa("Lendo o sinal das válvulas no mestre" + (modoSetup ? " (modo setup)" : "") + "…");
                    Instant limite = Instant.now().plus(esperaRede.multipliedBy(2));
                    String ultimoErro = "";
                    while (true) {
                        parouSeCancelado();
                        try {
                            java.util.List<SinalValvula> l = modoSetup
                                    ? envio.lerSinalSetup(Duration.ofSeconds(5))
                                    : envio.lerSinal(Duration.ofSeconds(5));
                            o.etapa("Lendo a versão do mestre…");
                            Optional<String> versao = envio.lerVersaoMestre(modoSetup, Duration.ofSeconds(5));
                            o.progresso(1.0);
                            return new LeituraMestre(l, versao, modoSetup);
                        } catch (IOException e) {
                            ultimoErro = e.getMessage();
                        }
                        if (Instant.now().isAfter(limite)) {
                            throw new IOException("O PC entrou na rede " + ssid + ", mas a página do mestre não respondeu: " + ultimoErro);
                        }
                        Thread.sleep(1500);
                    }
                });
    }

    /**
     * Usa o botão do mestre para pôr (ou tirar) todas as válvulas cadastradas em modo setup.
     * Só funciona com o mestre em modo setup (rede CONTROLADOR_&lt;id&gt;).
     */
    public Optional<Boolean> comandarSetupValvulas(int idMestre, boolean ativar, String senha, Ouvinte o)
            throws IOException, InterruptedException {
        String setup = LeitorDashboardMestre.ssidSetup(idMestre);
        String normal = LeitorDashboardMestre.ssid(idMestre);
        return naRede(setup, () -> {
                    try {
                        if (wifi.redesVisiveis().contains(normal)) {
                            return "O mestre " + idMestre + " está no modo normal (rede " + normal
                                    + "). Esse comando só existe com o mestre em modo setup.";
                        }
                    } catch (IOException ignorada) { }
                    return "Confira o Device ID, se o mestre " + idMestre + " está em modo setup e se o PC está perto dele.";
                },
                "do mestre (nenhum endereço 192.168.4.x)", envio::ipDoPc, senha, o, ip -> {
                    o.etapa(ativar ? "Mandando as válvulas para modo setup…" : "Retirando o modo setup das válvulas…");
                    Optional<Boolean> estado = envio.comandarSetup(ativar, Duration.ofSeconds(6));
                    o.progresso(1.0);
                    return estado;
                });
    }

    private <T> T naRede(String ssid, java.util.function.Supplier<String> dicaRede, String deQuem, java.util.function.Supplier<Optional<String>> ipDoPc,
                         String senha, Ouvinte o, NaRede<T> acao) throws IOException, InterruptedException {
        cancelado.set(false);
        Optional<String> anterior = wifi.redeAtual().filter(r -> !r.equals(ssid));

        o.etapa("Procurando a rede " + ssid + "…");
        Instant fim = Instant.now().plus(esperaRede);
        while (!wifi.redesVisiveis().contains(ssid)) {
            parouSeCancelado();
            if (Instant.now().isAfter(fim)) {
                throw new IOException("A rede " + ssid + " não apareceu. " + dicaRede.get());
            }
            Thread.sleep(1500);
        }

        boolean entrou = false;
        try {
            o.etapa("Entrando na rede " + ssid + "…");
            wifi.conectar(ssid, senha, esperaRede);
            entrou = true;
            parouSeCancelado();

            o.etapa("Esperando o PC receber um IP " + deQuem.replaceAll(" \\(.*", "") + "…");
            Instant limiteIp = Instant.now().plus(esperaRede);
            Optional<String> ip = ipDoPc.get();
            while (ip.isEmpty()) {
                parouSeCancelado();
                if (Instant.now().isAfter(limiteIp)) {
                    throw new IOException("O PC entrou na rede " + ssid + ", mas não recebeu IP " + deQuem
                            + ". Confira a senha da rede e tente de novo.");
                }
                Thread.sleep(1000);
                ip = ipDoPc.get();
            }
            return acao.executar(ip.get());
        } finally {
            if (entrou || wifi.redeAtual().filter(ssid::equals).isPresent()) {
                o.etapa(anterior.map(a -> "Voltando para a rede " + a + "…").orElse("Saindo da rede " + ssid + "…"));
                try {
                    wifi.voltarPara(anterior);
                } catch (IOException e) {
                    o.etapa("Não consegui voltar para a rede de antes: " + e.getMessage());
                }
                wifi.esquecer(ssid);
            }
        }
    }

    private void parouSeCancelado() throws IOException {
        if (cancelado.get()) {
            throw new IOException("Atualização cancelada.");
        }
    }

    /** Envio de mentira (modo simulado): finge mandar o arquivo em uns 5 s. */
    public static Envio envioSimulado() {
        return new Envio() {
            @Override
            public Optional<URI> localizar(Duration limite) {
                return Optional.of(URI.create("http://192.168.4.1:8082"));
            }

            @Override
            public EnvioFirmware.Resultado enviar(URI base, ArquivoFirmware a, Ouvinte o, AtomicBoolean cancelado)
                    throws IOException {
                for (int i = 1; i <= 50; i++) {
                    if (cancelado.get()) {
                        throw new IOException("Envio cancelado.");
                    }
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrompido.", e);
                    }
                    o.progresso(i / 50.0);
                }
                return new EnvioFirmware.Resultado(true, "A válvula gravou o firmware e está reiniciando (simulado).");
            }

            @Override
            public Optional<InfoValvulaWifi> lerInfo(int valvula, Duration limite) {
                return Optional.of(new InfoValvulaWifi(valvula, 1000L + valvula * 137L, "V4.3 (simulada)", Instant.now(), valvula));
            }

            @Override
            public Optional<Boolean> comandarSetup(boolean ativar, Duration limite) {
                return Optional.of(ativar);
            }

            @Override
            public SaidaSetupValvula.Resultado sairDoSetup(Duration limite) {
                return SaidaSetupValvula.Resultado.REINICIANDO;
            }

            @Override
            public Optional<String> lerVersaoMestre(boolean modoSetup, Duration limite) {
                return Optional.of("V3.1 LoRa&Mesh (11/09/2026)");
            }

            @Override
            public java.util.List<SinalValvula> lerSinal(Duration limite) {
                String[] c = {"MUITO BOA", "BOA", "BOA", "RAZOAVEL", "MUITO BOA", "RUIM"};
                java.util.List<SinalValvula> l = new java.util.ArrayList<>();
                for (int i = 1; i <= 20; i++) {
                    boolean off = i == 7;
                    boolean mesh = i >= 15 && i <= 18; // válvulas mesh: sem RSSI/SNR, que são só do LoRa
                    l.add(new SinalValvula(i, off || mesh ? 0 : -85 - (i * 3 % 30), off || mesh ? 0 : 9 - (i * 7 % 15),
                            off ? 0 : 50 + (i * 13 % 45), off ? "----" : c[i % c.length], off ? "offline" : "consolidado",
                            Instant.now(), off ? "" : mesh ? "Mesh" : "LoRa"));
                }
                return l;
            }
        };
    }
}
