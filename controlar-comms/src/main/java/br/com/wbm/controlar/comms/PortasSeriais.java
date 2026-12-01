package br.com.wbm.controlar.comms;

import com.fazecast.jSerialComm.SerialPort;

import java.util.Arrays;
import java.util.List;

/** Lista as portas seriais do PC (RF01). */
public final class PortasSeriais {
    private PortasSeriais() {
    }

    public record Porta(String nome, String descricao) {
        @Override
        public String toString() {
            return descricao.isBlank() || descricao.equals(nome) ? nome : nome + " - " + descricao;
        }
    }

    public static List<Porta> listar() {
        try {
            return Arrays.stream(SerialPort.getCommPorts())
                    .map(p -> new Porta(p.getSystemPortName(), p.getPortDescription()))
                    .toList();
        } catch (RuntimeException | LinkageError e) {
            // Sem biblioteca nativa (ambiente sem serial): lista vazia em vez de travar a tela.
            return List.of();
        }
    }
}
