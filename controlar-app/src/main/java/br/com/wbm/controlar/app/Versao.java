package br.com.wbm.controlar.app;

/** Versão do app, lida do manifesto do jar (vai no título e nos relatórios). */
public final class Versao {
    private Versao() {
    }

    public static String atual() {
        String v = Versao.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }
}
