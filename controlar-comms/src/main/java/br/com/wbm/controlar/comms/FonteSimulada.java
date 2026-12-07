package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ComandoSetpoint;
import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FonteDeDados;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.Varredura;
import br.com.wbm.controlar.core.VersoesFirmware;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Mestre de mentira para desenvolver e demonstrar sem hardware (plano, Etapa 4).
 * As válvulas andam devagar até o setpoint; algumas têm estados fixos para mostrar cada cor do card:
 * 4 = erro 3, 7 = sem comunicação (7), 9 = manual local (30), 12 = standby (150).
 * Como num mestre real com 18 válvulas cadastradas, a 19 e a 20 voltam tudo zerado (não cadastradas).
 *
 * <p>Os controles {@link #definirChanceTimeout} e {@link #definirMestreDesligado} podem ser
 * mudados de outra thread (tela) enquanto o ciclo roda, para demonstrar falhas.
 */
public final class FonteSimulada implements FonteDeDados {
    /** Válvulas cadastradas no mestre simulado; as acima disso ficam com os registradores zerados. */
    static final int CADASTRADAS = 18;
    private final Random aleatorio;
    private volatile double chanceTimeout;
    private volatile boolean mestreDesligado;
    private final long atrasoMs;
    private final Clock relogio;
    private final int[] posicao = new int[21];
    private final int[] setpoint = new int[21];
    private boolean conectado;

    public FonteSimulada() {
        this(new Random(), 0.03, 40, Clock.systemDefaultZone());
    }

    public FonteSimulada(Random aleatorio, double chanceTimeout, long atrasoMs, Clock relogio) {
        this.aleatorio = aleatorio;
        this.chanceTimeout = chanceTimeout;
        this.atrasoMs = atrasoMs;
        this.relogio = relogio;
        for (int no = 1; no <= 20; no++) {
            setpoint[no] = 10 * (1 + aleatorio.nextInt(10));
            posicao[no] = aleatorio.nextInt(101);
        }
        setpoint[12] = LeituraValvula.SETPOINT_STANDBY;
    }

    @Override
    public void conectar() {
        conectado = true;
    }

    @Override
    public void desconectar() {
        conectado = false;
    }

    @Override
    public boolean conectado() {
        return conectado;
    }

    /** Aceita o setpoint como o mestre real: 1 a 100 e 150 mudam o alvo; 199 e 250 não mudam nada aqui. */
    @Override
    public void escreverSetpoint(int valvula, int valor) throws FalhaComunicacao {
        ComandoSetpoint.validar(valvula, valor);
        if (!conectado) {
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Simulador desconectado");
        }
        dormir(atrasoMs);
        if (mestreDesligado) {
            throw new FalhaComunicacao(ResultadoLeitura.TIMEOUT, "Simulador: mestre desligado, sem resposta");
        }
        if (valor <= 100 || valor == LeituraValvula.SETPOINT_STANDBY) {
            synchronized (this) {
                setpoint[valvula] = valor;
            }
        }
    }

    @Override
    public Varredura lerVarredura(int quantidade) throws FalhaComunicacao {
        if (!conectado) {
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Simulador desconectado");
        }
        long inicio = System.nanoTime();
        dormir(atrasoMs);
        if (mestreDesligado) {
            throw new FalhaComunicacao(ResultadoLeitura.TIMEOUT, "Simulador: mestre desligado, sem resposta");
        }
        if (aleatorio.nextDouble() < chanceTimeout) {
            throw new FalhaComunicacao(ResultadoLeitura.TIMEOUT, "Simulador: mestre não respondeu");
        }
        if (aleatorio.nextInt(30) == 0) {
            int no = 1 + aleatorio.nextInt(20);
            if (setpoint[no] != LeituraValvula.SETPOINT_STANDBY) {
                setpoint[no] = 10 * (1 + aleatorio.nextInt(10));
            }
        }
        List<LeituraValvula> lista = new ArrayList<>(quantidade);
        for (int no = 1; no <= quantidade; no++) {
            if (no > CADASTRADAS) {
                lista.add(new LeituraValvula(no, 0, 0, 0, 0)); // o mestre não escreve os registradores dela
                continue;
            }
            if (setpoint[no] != LeituraValvula.SETPOINT_STANDBY && posicao[no] != setpoint[no]) {
                posicao[no] += Integer.signum(setpoint[no] - posicao[no]);
            }
            int erro = switch (no) {
                case 4 -> 3;
                case 7 -> 7;
                case 9 -> 30;
                default -> 0;
            };
            int temperatura = 28 + no % 5 + aleatorio.nextInt(2);
            lista.add(new LeituraValvula(no, setpoint[no], posicao[no], erro, temperatura));
        }
        return Varredura.ok(relogio.instant(), (System.nanoTime() - inicio) / 1_000_000, lista);
    }

    /**
     * Versões de mentira: mestre V3.1, quase todas as válvulas no build 26.11.29.03,
     * a 5 e a 15 numa versão antiga e a 7 (sem comunicação) sem informação.
     */
    @Override
    public VersoesFirmware lerFirmware() throws FalhaComunicacao {
        if (!conectado) {
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Simulador desconectado");
        }
        int[] bloco = new int[VersoesFirmware.QUANTIDADE_REGISTRADORES];
        bloco[0] = 31;
        bloco[1] = 2611;
        bloco[2] = 2903;
        for (int no = 1; no <= 20; no++) {
            boolean antiga = no == 5 || no == 15;
            boolean semInfo = no == 7;
            bloco[10 + no] = semInfo ? 0 : (antiga ? 2610 : 2611);
            bloco[30 + no] = semInfo ? 0 : (antiga ? 1501 : 2903);
            bloco[50 + no] = semInfo ? VersoesFirmware.NUNCA_ANUNCIOU : no % 12;
        }
        return VersoesFirmware.decodificar(relogio.instant(), bloco);
    }

    /** Probabilidade (0 a 1) de cada varredura terminar em timeout. */
    public void definirChanceTimeout(double chance) {
        if (chance < 0 || chance > 1) {
            throw new IllegalArgumentException("Chance deve estar entre 0 e 1");
        }
        this.chanceTimeout = chance;
    }

    /** Simula o mestre sem energia ou cabo RS-485 solto: toda leitura dá timeout. */
    public void definirMestreDesligado(boolean desligado) {
        this.mestreDesligado = desligado;
    }

    private static void dormir(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public String descricao() {
        return "Simulador (sem hardware)";
    }
}
