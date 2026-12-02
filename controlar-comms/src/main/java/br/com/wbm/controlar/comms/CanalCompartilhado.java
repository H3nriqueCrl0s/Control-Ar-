package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Porta serial que vários mestres podem usar ao mesmo tempo (mestres no mesmo barramento RS-485,
 * com IDs diferentes). A porta física abre uma vez só e fecha quando o último mestre desconecta;
 * cada pergunta/resposta Modbus roda com a porta travada ({@link #trava()}), então as leituras não se misturam.
 */
public final class CanalCompartilhado implements CanalSerial {
    private static final Map<String, Entrada> ABERTAS = new HashMap<>();

    private static final class Entrada {
        final CanalSerial real;
        final ConfiguracaoSerial cfg;
        int usuarios;

        Entrada(CanalSerial real, ConfiguracaoSerial cfg) {
            this.real = real;
            this.cfg = cfg;
        }
    }

    private final ConfiguracaoSerial cfg;
    private final Function<ConfiguracaoSerial, CanalSerial> fabrica;
    private Entrada entrada;

    public CanalCompartilhado(ConfiguracaoSerial cfg) {
        this(cfg, CanalJSerialComm::new);
    }

    CanalCompartilhado(ConfiguracaoSerial cfg, Function<ConfiguracaoSerial, CanalSerial> fabrica) {
        this.cfg = cfg;
        this.fabrica = fabrica;
    }

    static String chave(String porta) {
        return porta.strip().toUpperCase(java.util.Locale.ROOT);
    }

    @Override
    public void abrir() throws IOException {
        synchronized (ABERTAS) {
            if (entrada != null) {
                return;
            }
            String k = chave(cfg.porta());
            Entrada e = ABERTAS.get(k);
            if (e == null) {
                CanalSerial real = fabrica.apply(cfg);
                real.abrir();
                e = new Entrada(real, cfg);
                ABERTAS.put(k, e);
            } else if (!mesmosParametros(e.cfg, cfg)) {
                throw new IOException(cfg.porta() + " já está aberta por outro mestre com " + e.cfg.baudRate() + " baud, "
                        + e.cfg.dataBits() + e.cfg.paridade().name().charAt(0) + e.cfg.stopBits()
                        + ". Mestres na mesma porta precisam usar os mesmos parâmetros seriais.");
            }
            e.usuarios++;
            entrada = e;
        }
    }

    static boolean mesmosParametros(ConfiguracaoSerial a, ConfiguracaoSerial b) {
        return a.baudRate() == b.baudRate() && a.dataBits() == b.dataBits()
                && a.paridade() == b.paridade() && a.stopBits() == b.stopBits();
    }

    /** Quantos mestres usam a porta agora (0 = fechada). */
    public static int usuarios(String porta) {
        synchronized (ABERTAS) {
            Entrada e = ABERTAS.get(chave(porta));
            return e == null ? 0 : e.usuarios;
        }
    }

    private CanalSerial real() throws IOException {
        Entrada e = entrada;
        if (e == null) {
            throw new IOException("Porta fechada");
        }
        return e.real;
    }

    @Override
    public boolean aberto() {
        Entrada e = entrada;
        return e != null && e.real.aberto();
    }

    @Override
    public void escrever(byte[] dados) throws IOException {
        real().escrever(dados);
    }

    @Override
    public int ler(byte[] destino, int deslocamento, int tamanho, long timeoutMs) throws IOException {
        return real().ler(destino, deslocamento, tamanho, timeoutMs);
    }

    @Override
    public void limparEntrada() throws IOException {
        real().limparEntrada();
    }

    @Override
    public Object trava() {
        Entrada e = entrada;
        return e != null ? e : this;
    }

    @Override
    public void close() {
        synchronized (ABERTAS) {
            Entrada e = entrada;
            entrada = null;
            if (e == null) {
                return;
            }
            e.usuarios--;
            if (e.usuarios <= 0) {
                ABERTAS.remove(chave(e.cfg.porta()), e);
                e.real.close();
            }
        }
    }
}
