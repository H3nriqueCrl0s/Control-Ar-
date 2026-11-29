package br.com.wbm.controlar.app;

import javafx.application.Application;

/**
 * Ponto de entrada. Fica separado da classe Application para o app rodar
 * também com o JavaFX no classpath (jar comum e jpackage).
 */
public final class Principal {
    private Principal() {
    }

    public static void main(String[] args) {
        Application.launch(JanelaPrincipal.class, args);
    }
}
