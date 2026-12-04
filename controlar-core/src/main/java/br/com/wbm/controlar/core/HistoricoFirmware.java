package br.com.wbm.controlar.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Histórico das atualizações de firmware feitas pelo app, num TXT que só cresce
 * ({@code atualizacoes_firmware.txt} na pasta dos relatórios). Uma linha por tentativa.
 */
public final class HistoricoFirmware {
    public static final String ARQUIVO = "atualizacoes_firmware.txt";
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final String CABECALHO = """
            ATUALIZAÇÕES DE FIRMWARE DAS VÁLVULAS - ControlAR Monitor
            Data e hora         | Válvula | Arquivo                                  | Tamanho  | Resultado
            --------------------+---------+------------------------------------------+----------+----------
            """;

    private HistoricoFirmware() {
    }

    public static String linha(LocalDateTime quando, int valvula, String arquivo, long tamanho, boolean sucesso, String detalhe) {
        return String.format("%-19s | %7s | %-40s | %8s | %s%n",
                DATA.format(quando),
                String.format("%02d", valvula),
                arquivo.length() > 40 ? arquivo.substring(0, 37) + "..." : arquivo,
                ArquivoFirmware.tamanhoLegivel(tamanho),
                (sucesso ? "OK" : "FALHOU") + (detalhe == null || detalhe.isBlank() ? "" : ": " + detalhe));
    }

    /** Acrescenta a linha ao histórico em {@code pasta}, criando o arquivo com cabeçalho na primeira vez. */
    public static Path registrar(Path pasta, String linha) throws IOException {
        Files.createDirectories(pasta);
        Path destino = pasta.resolve(ARQUIVO);
        if (!Files.exists(destino)) {
            Files.writeString(destino, CABECALHO.replace("\n", System.lineSeparator()), StandardCharsets.UTF_8);
        }
        Files.writeString(destino, linha, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        return destino;
    }
}
