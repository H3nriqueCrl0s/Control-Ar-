package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.ResultadoLeitura;

/**
 * Monta e confere quadros Modbus RTU: leitura (funções 03 e 04) e escrita de um registrador (06),
 * usada só para o setpoint das válvulas (40001 a 40020).
 */
public final class QuadroModbus {
    /** Limite do protocolo para leitura de registradores. */
    public static final int MAX_REGISTRADORES = 125;

    private QuadroModbus() {
    }

    /** Requisição de 8 bytes: [id, função, endHi, endLo, qtdHi, qtdLo, crcLo, crcHi]. */
    public static byte[] requisicaoLeitura(int deviceId, FuncaoLeitura funcao, int endereco, int quantidade) {
        if (deviceId < 1 || deviceId > 247) {
            throw new IllegalArgumentException("Device ID fora de 1 a 247");
        }
        if (endereco < 0 || endereco > 0xFFFF) {
            throw new IllegalArgumentException("Endereço fora de 0 a 65535: " + endereco);
        }
        if (quantidade < 1 || quantidade > MAX_REGISTRADORES) {
            throw new IllegalArgumentException("Quantidade fora de 1 a " + MAX_REGISTRADORES);
        }
        byte[] q = new byte[8];
        q[0] = (byte) deviceId;
        q[1] = (byte) funcao.codigo();
        q[2] = (byte) (endereco >> 8);
        q[3] = (byte) endereco;
        q[4] = (byte) (quantidade >> 8);
        q[5] = (byte) quantidade;
        int crc = crc16(q, 6);
        q[6] = (byte) crc;
        q[7] = (byte) (crc >> 8);
        return q;
    }

    public static final int FUNCAO_ESCRITA = 0x06;

    /** Escrita de um registrador (função 06): [id, 06, endHi, endLo, valHi, valLo, crcLo, crcHi]. */
    public static byte[] requisicaoEscrita(int deviceId, int endereco, int valor) {
        if (deviceId < 1 || deviceId > 247) {
            throw new IllegalArgumentException("Device ID fora de 1 a 247");
        }
        if (endereco < 0 || endereco > 0xFFFF) {
            throw new IllegalArgumentException("Endereço fora de 0 a 65535: " + endereco);
        }
        if (valor < 0 || valor > 0xFFFF) {
            throw new IllegalArgumentException("Valor fora de 0 a 65535: " + valor);
        }
        byte[] q = new byte[8];
        q[0] = (byte) deviceId;
        q[1] = (byte) FUNCAO_ESCRITA;
        q[2] = (byte) (endereco >> 8);
        q[3] = (byte) endereco;
        q[4] = (byte) (valor >> 8);
        q[5] = (byte) valor;
        int crc = crc16(q, 6);
        q[6] = (byte) crc;
        q[7] = (byte) (crc >> 8);
        return q;
    }

    /** Confere a resposta da função 06: o escravo devolve o mesmo quadro (eco) ou uma exceção. */
    public static void conferirEcoEscrita(byte[] r, int tamanho, byte[] requisicao) throws FalhaComunicacao {
        if (tamanho < 5) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA, "Resposta curta: " + tamanho + " bytes");
        }
        if (!crcValido(r, tamanho)) {
            throw new FalhaComunicacao(ResultadoLeitura.ERRO_CRC, "CRC inválido na resposta");
        }
        if (r[0] != requisicao[0]) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA,
                    "Respondeu o ID " + (r[0] & 0xFF) + ", esperado " + (requisicao[0] & 0xFF));
        }
        int f = r[1] & 0xFF;
        if (f == (FUNCAO_ESCRITA | 0x80)) {
            int codigo = r[2] & 0xFF;
            throw new FalhaComunicacao(ResultadoLeitura.EXCECAO_MODBUS,
                    "Exceção Modbus " + codigo + " (" + descreverExcecao(codigo) + ")");
        }
        if (tamanho != 8 || !java.util.Arrays.equals(r, 0, 6, requisicao, 0, 6)) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA, "Eco da escrita não confere");
        }
    }

    /** CRC-16/MODBUS (polinômio 0xA001, início 0xFFFF). Byte baixo vai primeiro no quadro. */
    public static int crc16(byte[] dados, int tamanho) {
        int crc = 0xFFFF;
        for (int i = 0; i < tamanho; i++) {
            crc ^= dados[i] & 0xFF;
            for (int b = 0; b < 8; b++) {
                crc = (crc & 1) != 0 ? (crc >>> 1) ^ 0xA001 : crc >>> 1;
            }
        }
        return crc & 0xFFFF;
    }

    /** Confere o CRC dos últimos 2 bytes de um quadro completo. */
    public static boolean crcValido(byte[] quadro, int tamanho) {
        if (tamanho < 4) {
            return false;
        }
        int crc = crc16(quadro, tamanho - 2);
        return (quadro[tamanho - 2] & 0xFF) == (crc & 0xFF) && (quadro[tamanho - 1] & 0xFF) == (crc >> 8);
    }

    /**
     * Interpreta uma resposta completa de leitura.
     *
     * @return valores dos registradores, 0 a 65535
     */
    public static int[] decodificarResposta(byte[] r, int tamanho, int deviceId, FuncaoLeitura funcao,
                                            int quantidade) throws FalhaComunicacao {
        if (tamanho < 5) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA, "Resposta curta: " + tamanho + " bytes");
        }
        if (!crcValido(r, tamanho)) {
            throw new FalhaComunicacao(ResultadoLeitura.ERRO_CRC, "CRC inválido na resposta");
        }
        if ((r[0] & 0xFF) != deviceId) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA,
                    "Respondeu o ID " + (r[0] & 0xFF) + ", esperado " + deviceId);
        }
        int f = r[1] & 0xFF;
        if (f == (funcao.codigo() | 0x80)) {
            int codigo = r[2] & 0xFF;
            throw new FalhaComunicacao(ResultadoLeitura.EXCECAO_MODBUS,
                    "Exceção Modbus " + codigo + " (" + descreverExcecao(codigo) + ")");
        }
        if (f != funcao.codigo()) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA, "Função inesperada na resposta: " + f);
        }
        int bytes = r[2] & 0xFF;
        if (bytes != quantidade * 2 || tamanho != 5 + bytes) {
            throw new FalhaComunicacao(ResultadoLeitura.RESPOSTA_INVALIDA,
                    "Tamanho inesperado: " + bytes + " bytes de dados para " + quantidade + " registradores");
        }
        int[] valores = new int[quantidade];
        for (int i = 0; i < quantidade; i++) {
            valores[i] = ((r[3 + 2 * i] & 0xFF) << 8) | (r[4 + 2 * i] & 0xFF);
        }
        return valores;
    }

    public static String descreverExcecao(int codigo) {
        return switch (codigo) {
            case 1 -> "função não suportada";
            case 2 -> "endereço inválido";
            case 3 -> "valor inválido";
            case 4 -> "falha no escravo";
            case 6 -> "escravo ocupado";
            default -> "código " + codigo;
        };
    }
}
