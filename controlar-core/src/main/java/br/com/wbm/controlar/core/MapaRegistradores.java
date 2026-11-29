package br.com.wbm.controlar.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Onde cada dado das válvulas fica no mestre. Carregado de um arquivo .properties
 * para poder mudar sem recompilar (plano, Etapa 3).
 */
public record MapaRegistradores(
        String versao,
        int baseErro,
        int basePosicao,
        int baseTemperatura,
        int baseSetpoint,
        int valvulasMaximo,
        int enderecoReferencia,
        boolean temperaturaComSinal) {

    public static final String RECURSO_PADRAO = "/registradores.properties";
    private static final int PRIMEIRO_LEITURA = 30001;
    private static final int ULTIMO_LEITURA = 39999;

    public MapaRegistradores {
        if (valvulasMaximo < 1 || valvulasMaximo > 20) {
            throw new IllegalArgumentException("valvulas.maximo deve estar entre 1 e 20");
        }
        validarFaixa("registrador.erro.base", baseErro, valvulasMaximo);
        validarFaixa("registrador.posicao.base", basePosicao, valvulasMaximo);
        validarFaixa("registrador.temperatura.base", baseTemperatura, valvulasMaximo);
        validarFaixa("registrador.setpoint.base", baseSetpoint, valvulasMaximo);
        if (enderecoReferencia > Math.min(Math.min(baseErro, basePosicao), Math.min(baseTemperatura, baseSetpoint))) {
            throw new IllegalArgumentException("endereco.referencia maior que um registrador do mapa");
        }
    }

    private static void validarFaixa(String nome, int base, int quantidade) {
        int ultimo = base + quantidade - 1;
        if (base < PRIMEIRO_LEITURA || ultimo > ULTIMO_LEITURA) {
            throw new IllegalArgumentException(
                    nome + "=" + base + ": só registradores de leitura 30001 a 39999 são aceitos");
        }
    }

    /** Mapa embutido no app (firmware rev2_4, preliminar). */
    public static MapaRegistradores padrao() {
        try (InputStream in = MapaRegistradores.class.getResourceAsStream(RECURSO_PADRAO)) {
            if (in == null) {
                throw new IllegalStateException("Recurso " + RECURSO_PADRAO + " não encontrado");
            }
            Properties p = new Properties();
            p.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            return de(p);
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao ler o mapa padrão", e);
        }
    }

    public static MapaRegistradores carregar(Path arquivo) throws IOException {
        try (Reader r = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8)) {
            Properties p = new Properties();
            p.load(r);
            return de(p);
        }
    }

    /**
     * Usa, nesta ordem: o arquivo indicado em -Dcontrolar.mapa, o registradores.properties
     * da pasta atual, ou o mapa embutido.
     */
    public static MapaRegistradores localizar() throws IOException {
        String indicado = System.getProperty("controlar.mapa");
        if (indicado != null && !indicado.isBlank()) {
            return carregar(Path.of(indicado));
        }
        Path local = Path.of("registradores.properties");
        if (Files.isRegularFile(local)) {
            return carregar(local);
        }
        return padrao();
    }

    public static MapaRegistradores de(Properties p) {
        return new MapaRegistradores(
                p.getProperty("mapa.versao", "sem-versao").trim(),
                inteiro(p, "registrador.erro.base"),
                inteiro(p, "registrador.posicao.base"),
                inteiro(p, "registrador.temperatura.base"),
                inteiro(p, "registrador.setpoint.base"),
                inteiro(p, "valvulas.maximo"),
                inteiro(p, "endereco.referencia"),
                Boolean.parseBoolean(p.getProperty("temperatura.com.sinal", "true").trim()));
    }

    private static int inteiro(Properties p, String chave) {
        String v = p.getProperty(chave);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("Falta a chave " + chave + " no mapa de registradores");
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(chave + " não é um número: " + v, e);
        }
    }

    /** Endereço (0 a 65535) que vai no quadro Modbus para um registrador. */
    public int endereco(int registrador) {
        return registrador - enderecoReferencia;
    }
}
