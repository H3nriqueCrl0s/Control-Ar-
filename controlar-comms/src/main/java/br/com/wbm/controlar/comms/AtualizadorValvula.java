package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ArquivoFirmware;
import br.com.wbm.controlar.core.InfoValvulaWifi;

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
     * Acha a rede VALVULA_n, entra nela, espera o IP, roda a ação e devolve o PC para a rede de antes
     * (mesmo se der erro).
     */
    private <T> T naRedeDaValvula(int valvula, String senha, Ouvinte o, NaRede<T> acao)
            throws IOException, InterruptedException {
        cancelado.set(false);
        String ssid = ssid(valvula);
        Optional<String> anterior = wifi.redeAtual().filter(r -> !r.equals(ssid));

        o.etapa("Procurando a rede " + ssid + "…");
        Instant fim = Instant.now().plus(esperaRede);
        while (!wifi.redesVisiveis().contains(ssid)) {
            parouSeCancelado();
            if (Instant.now().isAfter(fim)) {
                throw new IOException("A rede " + ssid + " não apareceu. Confira se a válvula " + valvula
                        + " está em modo setup e se o PC está perto dela.");
            }
            Thread.sleep(1500);
        }

        boolean entrou = false;
        try {
            o.etapa("Entrando na rede " + ssid + "…");
            wifi.conectar(ssid, senha, esperaRede);
            entrou = true;
            parouSeCancelado();

            o.etapa("Esperando o PC receber um IP da válvula…");
            Instant limiteIp = Instant.now().plus(esperaRede);
            Optional<String> ip = envio.ipDoPc();
            while (ip.isEmpty()) {
                parouSeCancelado();
                if (Instant.now().isAfter(limiteIp)) {
                    throw new IOException("O PC entrou na rede " + ssid + ", mas não recebeu IP da válvula "
                            + "(nenhum endereço 192.168.4.x). Confira a senha da rede e tente de novo.");
                }
                Thread.sleep(1000);
                ip = envio.ipDoPc();
            }
            return acao.executar(ip.get());
        } finally {
            if (entrou || wifi.redeAtual().filter(ssid::equals).isPresent()) {
                o.etapa(anterior.map(a -> "Voltando para a rede " + a + "…").orElse("Saindo da rede da válvula…"));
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
                return Optional.of(new InfoValvulaWifi(valvula, 1000L + valvula * 137L, "V4.3 (simulada)", Instant.now()));
            }
        };
    }
}
