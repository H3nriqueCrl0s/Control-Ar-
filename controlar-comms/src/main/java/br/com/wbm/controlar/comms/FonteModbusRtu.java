package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ComandoSetpoint;
import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.DecodificadorRegistradores;
import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FonteDeDados;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.Varredura;
import br.com.wbm.controlar.core.VersoesFirmware;

import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.function.Function;

/**
 * Lê o ESP32 mestre real. Cada varredura faz 4 requisições, uma por bloco do mapa
 * (erro, posição, temperatura, setpoint), cada uma com as N válvulas do ciclo.
 */
public final class FonteModbusRtu implements FonteDeDados {
    private final ConfiguracaoSerial cfg;
    private final MapaRegistradores mapa;
    private final Function<ConfiguracaoSerial, CanalSerial> fabricaCanal;
    private final Clock relogio;
    private CanalSerial canal;
    private ClienteModbusRtu cliente;

    public FonteModbusRtu(ConfiguracaoSerial cfg, MapaRegistradores mapa) {
        this(cfg, mapa, CanalCompartilhado::new, Clock.systemDefaultZone());
    }

    /** Construtor para testes, com canal falso. */
    public FonteModbusRtu(ConfiguracaoSerial cfg, MapaRegistradores mapa,
                          Function<ConfiguracaoSerial, CanalSerial> fabricaCanal, Clock relogio) {
        this.cfg = cfg;
        this.mapa = mapa;
        this.fabricaCanal = fabricaCanal;
        this.relogio = relogio;
    }

    @Override
    public void conectar() throws FalhaComunicacao {
        desconectar();
        CanalSerial c = fabricaCanal.apply(cfg);
        try {
            c.abrir();
        } catch (IOException e) {
            c.close();
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, e.getMessage(), e);
        }
        canal = c;
        cliente = new ClienteModbusRtu(c, cfg.deviceId(), cfg.timeoutMs(), cfg.tentativas());
        // Leitura de teste (RF04): um registrador de erro da válvula 1.
        try {
            cliente.ler(cfg.funcao(), mapa.endereco(mapa.baseErro()), 1);
        } catch (FalhaComunicacao f) {
            desconectar();
            throw f;
        }
    }

    @Override
    public void desconectar() {
        if (canal != null) {
            canal.close();
        }
        canal = null;
        cliente = null;
    }

    @Override
    public boolean conectado() {
        return canal != null && canal.aberto();
    }

    @Override
    public Varredura lerVarredura(int quantidade) throws FalhaComunicacao {
        if (cliente == null) {
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Não conectado");
        }
        if (quantidade < 1 || quantidade > mapa.valvulasMaximo()) {
            throw new IllegalArgumentException("Quantidade fora de 1 a " + mapa.valvulasMaximo());
        }
        long inicio = System.nanoTime();
        int[] erros = bloco(mapa.baseErro(), quantidade);
        int[] posicoes = bloco(mapa.basePosicao(), quantidade);
        int[] temperaturas = bloco(mapa.baseTemperatura(), quantidade);
        int[] setpoints = bloco(mapa.baseSetpoint(), quantidade);
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        List<LeituraValvula> leituras =
                DecodificadorRegistradores.decodificar(mapa, quantidade, erros, posicoes, temperaturas, setpoints);
        return Varredura.ok(relogio.instant(), ms, leituras);
    }

    @Override
    public void escreverSetpoint(int valvula, int valor) throws FalhaComunicacao {
        ComandoSetpoint.validar(valvula, valor);
        if (cliente == null) {
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Não conectado");
        }
        cliente.escrever(ComandoSetpoint.endereco(valvula), valor);
    }

    /** Lê 30300 a 30370 numa requisição. Firmware antigo responde com exceção Modbus: não suportado. */
    @Override
    public VersoesFirmware lerFirmware() throws FalhaComunicacao {
        if (cliente == null) {
            throw new FalhaComunicacao(ResultadoLeitura.PORTA_INDISPONIVEL, "Não conectado");
        }
        try {
            int[] bloco = cliente.ler(cfg.funcao(), mapa.endereco(VersoesFirmware.REGISTRADOR_INICIAL),
                    VersoesFirmware.QUANTIDADE_REGISTRADORES);
            return VersoesFirmware.decodificar(relogio.instant(), bloco);
        } catch (FalhaComunicacao f) {
            if (f.tipo() == ResultadoLeitura.EXCECAO_MODBUS) {
                return VersoesFirmware.naoSuportado(relogio.instant());
            }
            throw f;
        }
    }

    private int[] bloco(int registradorBase, int quantidade) throws FalhaComunicacao {
        return cliente.ler(cfg.funcao(), mapa.endereco(registradorBase), quantidade);
    }

    @Override
    public String descricao() {
        return cfg.descricao() + ", mapa " + mapa.versao();
    }
}
