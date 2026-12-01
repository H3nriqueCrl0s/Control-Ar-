package br.com.wbm.controlar.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Grava um .txt por válvula do ciclo, sem nunca sobrescrever um arquivo (ERS RF22, RNF08). */
public final class GeradorRelatorios {
    private GeradorRelatorios() {
    }

    public static List<Path> gravar(RegistroCiclo ciclo, RelatorioTxt.Contexto ctx) throws IOException {
        Path pasta = ciclo.configuracao().pasta();
        Files.createDirectories(pasta);
        List<Path> gravados = new ArrayList<>();
        for (Map.Entry<Integer, NumeroSerie> e : ciclo.configuracao().series().entrySet()) {
            String texto = RelatorioTxt.gerar(ciclo, e.getKey(), ctx);
            String nome = RelatorioTxt.nomeArquivo(e.getValue(), ciclo.inicio(), ctx.fuso());
            gravados.add(gravarSemSobrescrever(pasta, nome, texto));
        }
        return gravados;
    }

    /** Se o nome já existe, tenta _2, _3... */
    static Path gravarSemSobrescrever(Path pasta, String nome, String texto) throws IOException {
        String base = nome.endsWith(".txt") ? nome.substring(0, nome.length() - 4) : nome;
        for (int n = 1; n < 1000; n++) {
            Path destino = pasta.resolve(n == 1 ? base + ".txt" : base + "_" + n + ".txt");
            try {
                Files.writeString(destino, texto.replace("\n", System.lineSeparator()), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                return destino;
            } catch (FileAlreadyExistsException ignorado) {
                // tenta o próximo nome
            }
        }
        throw new IOException("Não foi possível criar um nome livre para " + nome + " em " + pasta);
    }
}
