package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ConfiguracaoSerial;
import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;

/** Porta serial real (adaptador USB/RS-485) usando jSerialComm. */
public final class CanalJSerialComm implements CanalSerial {
    private final ConfiguracaoSerial cfg;
    private SerialPort porta;

    public CanalJSerialComm(ConfiguracaoSerial cfg) {
        this.cfg = cfg;
    }

    @Override
    public void abrir() throws IOException {
        SerialPort p;
        try {
            p = SerialPort.getCommPort(cfg.porta());
        } catch (RuntimeException e) {
            throw new IOException("Porta " + cfg.porta() + " não existe", e);
        }
        int paridade = switch (cfg.paridade()) {
            case NENHUMA -> SerialPort.NO_PARITY;
            case PAR -> SerialPort.EVEN_PARITY;
            case IMPAR -> SerialPort.ODD_PARITY;
        };
        int stop = cfg.stopBits() == 2 ? SerialPort.TWO_STOP_BITS : SerialPort.ONE_STOP_BIT;
        p.setComPortParameters(cfg.baudRate(), cfg.dataBits(), stop, paridade);
        p.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        p.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 50, 0);
        if (!p.openPort()) {
            throw new IOException("Não foi possível abrir " + cfg.porta() + " (em uso ou desconectada)");
        }
        porta = p;
    }

    @Override
    public boolean aberto() {
        return porta != null && porta.isOpen();
    }

    @Override
    public void escrever(byte[] dados) throws IOException {
        exigirAberta();
        int n = porta.writeBytes(dados, dados.length);
        if (n != dados.length) {
            throw new IOException("Falha ao escrever na porta " + cfg.porta());
        }
    }

    @Override
    public int ler(byte[] destino, int deslocamento, int tamanho, long timeoutMs) throws IOException {
        exigirAberta();
        long limite = System.nanoTime() + timeoutMs * 1_000_000;
        int lidos = 0;
        while (lidos < tamanho && System.nanoTime() < limite) {
            int n = porta.readBytes(destino, tamanho - lidos, deslocamento + lidos);
            if (n < 0) {
                throw new IOException("Porta " + cfg.porta() + " caiu durante a leitura");
            }
            lidos += n;
        }
        return lidos;
    }

    @Override
    public void limparEntrada() throws IOException {
        exigirAberta();
        int disponiveis = porta.bytesAvailable();
        if (disponiveis < 0) {
            throw new IOException("Porta " + cfg.porta() + " caiu");
        }
        if (disponiveis > 0) {
            porta.readBytes(new byte[disponiveis], disponiveis);
        }
    }

    private void exigirAberta() throws IOException {
        if (!aberto()) {
            throw new IOException("Porta " + cfg.porta() + " fechada");
        }
    }

    @Override
    public void close() {
        if (porta != null) {
            porta.closePort();
            porta = null;
        }
    }
}
