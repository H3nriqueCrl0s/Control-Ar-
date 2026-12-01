package br.com.wbm.controlar.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Arquivo .bin de firmware da válvula escolhido pelo operador. A válvula só aceita arquivos cujo nome
 * comece com {@code valvula_} e termine com {@code .bin} (setup.ino, otaValidarNomeArquivo); aqui o app
 * confere isso antes de enviar, e também se o arquivo parece uma imagem de ESP32 (primeiro byte 0xE9).
 */
public record ArquivoFirmware(Path caminho, String nome, long tamanho, Instant modificado, List<String> problemas) {

    /** Maior tamanho aceito: a partição OTA da válvula tem bem menos que isso. */
    public static final long TAMANHO_MAXIMO = 4L * 1024 * 1024;
    /** Primeiro byte de toda imagem de aplicação do ESP32. */
    public static final int MAGICO_ESP32 = 0xE9;

    public ArquivoFirmware {
        problemas = List.copyOf(problemas);
    }

    public boolean valido() {
        return problemas.isEmpty();
    }

    public static ArquivoFirmware ler(Path caminho) throws IOException {
        String nome = caminho.getFileName().toString();
        long tamanho = Files.size(caminho);
        Instant modificado = Files.getLastModifiedTime(caminho).toInstant();
        int primeiro;
        try (InputStream in = Files.newInputStream(caminho)) {
            primeiro = in.read();
        }
        return new ArquivoFirmware(caminho, nome, tamanho, modificado, conferir(nome, tamanho, primeiro));
    }

    /** Lista o que impede o envio; vazia quando o arquivo pode ir para a válvula. */
    public static List<String> conferir(String nome, long tamanho, int primeiroByte) {
        List<String> p = new ArrayList<>();
        if (!nome.startsWith("valvula_")) {
            p.add("O nome precisa começar com \"valvula_\" (a válvula recusa outro nome).");
        }
        if (!nome.endsWith(".bin")) {
            p.add("O arquivo precisa ter a extensão .bin.");
        }
        if (tamanho <= 0) {
            p.add("O arquivo está vazio.");
        } else if (tamanho > TAMANHO_MAXIMO) {
            p.add("O arquivo é grande demais para a válvula (" + tamanhoLegivel(tamanho) + ").");
        } else if (primeiroByte != MAGICO_ESP32) {
            p.add("O arquivo não parece um firmware de ESP32. Use o .bin gerado pela IDE (não o .merged.bin).");
        }
        return p;
    }

    public static String tamanhoLegivel(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024));
    }
}
