package br.com.wbm.controlar.core;

import java.util.List;
import java.util.Objects;

/**
 * Parâmetros da conexão com o mestre (ERS RF01 a RF03, RF06, RF07).
 *
 * @param porta         nome da porta (COM4, /dev/ttyUSB0)
 * @param baudRate      velocidade
 * @param dataBits      7 ou 8
 * @param paridade      paridade
 * @param stopBits      1 ou 2
 * @param deviceId      endereço Modbus do mestre, 1 a 247
 * @param timeoutMs     tempo máximo de espera por resposta
 * @param tentativas    tentativas por requisição antes de desistir
 * @param intervaloMs   pausa entre uma varredura e a próxima
 * @param funcao        função de leitura usada nos registradores 3xxxx
 */
public record ConfiguracaoSerial(
        String porta,
        int baudRate,
        int dataBits,
        Paridade paridade,
        int stopBits,
        int deviceId,
        int timeoutMs,
        int tentativas,
        int intervaloMs,
        FuncaoLeitura funcao) {

    public static final List<Integer> BAUD_RATES = List.of(9600, 19200, 38400, 57600, 115200);

    public ConfiguracaoSerial {
        Objects.requireNonNull(porta, "porta");
        Objects.requireNonNull(paridade, "paridade");
        Objects.requireNonNull(funcao, "funcao");
        if (porta.isBlank()) {
            throw new IllegalArgumentException("Escolha uma porta serial");
        }
        if (!BAUD_RATES.contains(baudRate)) {
            throw new IllegalArgumentException("BaudRate não suportado: " + baudRate);
        }
        if (dataBits != 7 && dataBits != 8) {
            throw new IllegalArgumentException("Data bits deve ser 7 ou 8");
        }
        if (stopBits != 1 && stopBits != 2) {
            throw new IllegalArgumentException("Stop bits deve ser 1 ou 2");
        }
        if (deviceId < 1 || deviceId > 247) {
            throw new IllegalArgumentException("Device ID deve estar entre 1 e 247");
        }
        if (timeoutMs < 50 || timeoutMs > 10_000) {
            throw new IllegalArgumentException("Timeout deve estar entre 50 e 10000 ms");
        }
        if (tentativas < 1 || tentativas > 10) {
            throw new IllegalArgumentException("Tentativas deve estar entre 1 e 10");
        }
        if (intervaloMs < 0 || intervaloMs > 3_600_000) {
            throw new IllegalArgumentException("Intervalo inválido: " + intervaloMs);
        }
    }

    /** Valores padrão do mestre ControlAR: 19200 8N1, ID 201, função 04 (confirmada na bancada em 30/11/2026). */
    public static ConfiguracaoSerial padrao(String porta) {
        return new ConfiguracaoSerial(porta, 19200, 8, Paridade.NENHUMA, 1, 201, 1000, 3, 1000, FuncaoLeitura.FC04);
    }

    public ConfiguracaoSerial comPorta(String novaPorta) {
        return new ConfiguracaoSerial(novaPorta, baudRate, dataBits, paridade, stopBits, deviceId, timeoutMs, tentativas, intervaloMs, funcao);
    }

    public ConfiguracaoSerial comBaudRate(int novo) {
        return new ConfiguracaoSerial(porta, novo, dataBits, paridade, stopBits, deviceId, timeoutMs, tentativas, intervaloMs, funcao);
    }

    public ConfiguracaoSerial comDeviceId(int novo) {
        return new ConfiguracaoSerial(porta, baudRate, dataBits, paridade, stopBits, novo, timeoutMs, tentativas, intervaloMs, funcao);
    }

    /** "8N1". */
    public String formato() {
        return "" + dataBits + paridade.letra() + stopBits;
    }

    /** Linha usada no relatório: "COM4 19200 8N1, ID 101, funcao 03, timeout 1000 ms, 3 tentativas". */
    public String descricao() {
        return "%s %d %s, ID %d, funcao %s, timeout %d ms, %d tentativas"
                .formatted(porta, baudRate, formato(), deviceId, funcao.rotulo(), timeoutMs, tentativas);
    }
}
