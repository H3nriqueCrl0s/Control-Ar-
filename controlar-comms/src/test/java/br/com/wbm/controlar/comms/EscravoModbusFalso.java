package br.com.wbm.controlar.comms;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Canal falso que se comporta como o ESP32 mestre respondendo Modbus RTU.
 * Guarda todas as requisições recebidas para os testes conferirem o que foi enviado.
 */
final class EscravoModbusFalso implements CanalSerial {
    enum Defeito { NENHUM, MUDO, CRC_ERRADO, EXCECAO_ENDERECO, PORTA_CAI }

    final Map<Integer, Integer> registradores = new HashMap<>();
    /** Registradores 4xxxx (setpoints), escritos pela função 06. */
    final Map<Integer, Integer> holding = new HashMap<>();
    final List<byte[]> requisicoes = new ArrayList<>();
    final int deviceId;
    Defeito defeito = Defeito.NENHUM;
    int falhasRestantes = Integer.MAX_VALUE;
    boolean falharAoAbrir;
    private boolean aberto;
    private byte[] pendente = new byte[0];
    private int lidoPendente;

    EscravoModbusFalso(int deviceId) {
        this.deviceId = deviceId;
    }

    /** Defeito só nas próximas {@code vezes} requisições. */
    void defeitoPor(Defeito d, int vezes) {
        defeito = d;
        falhasRestantes = vezes;
    }

    @Override
    public void abrir() throws IOException {
        if (falharAoAbrir) {
            throw new IOException("porta ocupada");
        }
        aberto = true;
    }

    @Override
    public boolean aberto() {
        return aberto;
    }

    @Override
    public void escrever(byte[] q) throws IOException {
        if (!aberto) {
            throw new IOException("fechada");
        }
        requisicoes.add(q.clone());
        Defeito d = falhasRestantes > 0 ? defeito : Defeito.NENHUM;
        if (falhasRestantes > 0 && defeito != Defeito.NENHUM) {
            falhasRestantes--;
        }
        if (d == Defeito.PORTA_CAI) {
            aberto = false;
            throw new IOException("USB removido");
        }
        if ((q[0] & 0xFF) != deviceId || d == Defeito.MUDO || !QuadroModbus.crcValido(q, q.length)) {
            pendente = new byte[0];
            lidoPendente = 0;
            return;
        }
        int funcao = q[1] & 0xFF;
        int endereco = ((q[2] & 0xFF) << 8) | (q[3] & 0xFF);
        int qtd = ((q[4] & 0xFF) << 8) | (q[5] & 0xFF);
        byte[] r;
        if (funcao == 6 && d != Defeito.EXCECAO_ENDERECO) {
            holding.put(endereco, qtd);
            r = java.util.Arrays.copyOf(q, 8);
        } else if (d == Defeito.EXCECAO_ENDERECO || (funcao != 3 && funcao != 4)) {
            r = new byte[]{(byte) deviceId, (byte) (funcao | 0x80), (byte) (funcao != 3 && funcao != 4 ? 1 : 2), 0, 0};
        } else {
            r = new byte[5 + 2 * qtd];
            r[0] = (byte) deviceId;
            r[1] = (byte) funcao;
            r[2] = (byte) (2 * qtd);
            for (int i = 0; i < qtd; i++) {
                int v = registradores.getOrDefault(endereco + i, 0);
                r[3 + 2 * i] = (byte) (v >> 8);
                r[4 + 2 * i] = (byte) v;
            }
        }
        int crc = QuadroModbus.crc16(r, r.length - 2);
        r[r.length - 2] = (byte) crc;
        r[r.length - 1] = (byte) (crc >> 8);
        if (d == Defeito.CRC_ERRADO) {
            r[r.length - 1] ^= 0x55;
        }
        pendente = r;
        lidoPendente = 0;
    }

    @Override
    public int ler(byte[] destino, int deslocamento, int tamanho, long timeoutMs) throws IOException {
        if (!aberto) {
            throw new IOException("fechada");
        }
        int n = Math.min(tamanho, pendente.length - lidoPendente);
        System.arraycopy(pendente, lidoPendente, destino, deslocamento, n);
        lidoPendente += n;
        return n;
    }

    @Override
    public void limparEntrada() {
        pendente = new byte[0];
        lidoPendente = 0;
    }

    @Override
    public void close() {
        aberto = false;
    }
}
