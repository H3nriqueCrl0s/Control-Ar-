package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Porta serial que vários mestres podem usar ao mesmo tempo (mestres no mesmo barramento RS-485,
 * com IDs diferentes). A porta física abre uma vez só e fecha quando o último mestre desconecta;
 * cada pergunta/resposta Modbus roda com a porta travada ({@link #trava()}), então as leituras não se misturam.
 *
 * <p>A trava é justa: os mestres se revezam na ordem em que pediram a porta. Se a porta cair (conversor USB
 * desconectado), ela é marcada como quebrada e fechada; o próximo mestre que reconectar abre uma porta nova,
 * sem esperar todos os outros desconectarem.
 */
public final class CanalCompartilhado implements CanalSerial {
    private static final Map<String, Entrada> ABERTAS = new HashMap<>();

    private static final class Entrada {
        final CanalSerial real;
        final ConfiguracaoSerial cfg;
        final ReentrantLock trava = new ReentrantLock(true);
        int usuarios;
        volatile boolean quebrada;

        Entrada(CanalSerial real, ConfiguracaoSerial cfg) {
            this.real = real;
            this.cfg = cfg;
        }
    }

    private final ConfiguracaoSerial cfg;
    private final Function<ConfiguracaoSerial, CanalSerial> fabrica;
    private final ReentrantLock travaPropria = new ReentrantLock(true);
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
            if (e != null && (e.quebrada || !e.real.aberto())) {
                // Porta caiu enquanto outros mestres ainda a usavam: descarta e abre de novo.
                descartar(k, e);
                e = null;
            }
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
        if (e == null || e.quebrada) {
            throw new IOException("Porta " + cfg.porta() + " fechada (caiu ou foi desconectada)");
        }
        return e.real;
    }

    @Override
    public boolean aberto() {
        Entrada e = entrada;
        return e != null && !e.quebrada && e.real.aberto();
    }

    @Override
    public void escrever(byte[] dados) throws IOException {
        try {
            real().escrever(dados);
        } catch (IOException ex) {
            marcarQuebrada();
            throw ex;
        }
    }

    @Override
    public int ler(byte[] destino, int deslocamento, int tamanho, long timeoutMs) throws IOException {
        try {
            return real().ler(destino, deslocamento, tamanho, timeoutMs);
        } catch (IOException ex) {
            marcarQuebrada();
            throw ex;
        }
    }

    @Override
    public void limparEntrada() throws IOException {
        try {
            real().limparEntrada();
        } catch (IOException ex) {
            marcarQuebrada();
            throw ex;
        }
    }

    @Override
    public Lock trava() {
        Entrada e = entrada;
        return e != null ? e.trava : travaPropria;
    }

    /** 3,5 caracteres no baud da porta (11 bits por caractere), com no mínimo 5 ms de folga para o RS-485 virar. */
    @Override
    public long silencioEntreQuadrosMs() {
        long tresEMeio = (long) Math.ceil(3.5 * 11 * 1000.0 / Math.max(1, cfg.baudRate()));
        return Math.max(5, tresEMeio);
    }

    /** Porta falhou: fecha a porta física e tira do mapa. Os outros mestres recebem "porta fechada" e reconectam. */
    private void marcarQuebrada() {
        Entrada e = entrada;
        if (e == null) {
            return;
        }
        synchronized (ABERTAS) {
            descartar(chave(e.cfg.porta()), e);
        }
    }

    private static void descartar(String chave, Entrada e) {
        e.quebrada = true;
        ABERTAS.remove(chave, e);
        e.real.close();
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
            if (e.usuarios <= 0 && !e.quebrada) {
                ABERTAS.remove(chave(e.cfg.porta()), e);
                e.real.close();
            }
        }
    }
}
