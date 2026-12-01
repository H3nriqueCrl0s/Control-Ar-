package br.com.wbm.controlar.app;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;

import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

/** Tema claro ou escuro. A escolha fica salva para a próxima vez que o app abrir. */
enum Tema {
    ESCURO("tema-escuro.css", "Tema escuro"),
    CLARO("tema-claro.css", "Tema claro");

    private static final String CHAVE = "tema";
    private static Tema atual;
    private static final List<Parent> raizes = new ArrayList<>();

    private final String arquivo;
    private final String nome;

    Tema(String arquivo, String nome) {
        this.arquivo = arquivo;
        this.nome = nome;
    }

    String nome() {
        return nome;
    }

    Tema outro() {
        return this == ESCURO ? CLARO : ESCURO;
    }

    static synchronized Tema atual() {
        if (atual == null) {
            String salvo = System.getProperty("controlar.tema");
            try {
                if (salvo == null) {
                    salvo = Preferences.userNodeForPackage(Tema.class).get(CHAVE, ESCURO.name());
                }
                atual = Tema.valueOf(salvo.toUpperCase());
            } catch (RuntimeException e) {
                atual = ESCURO;
            }
        }
        return atual;
    }

    /** Troca o tema de todas as telas abertas e salva a escolha. */
    static synchronized void trocar(Tema novo) {
        atual = novo;
        try {
            Preferences.userNodeForPackage(Tema.class).put(CHAVE, novo.name());
        } catch (RuntimeException e) {
            // Sem onde salvar: vale só nesta sessão.
        }
        raizes.removeIf(r -> r.getScene() == null && !(r instanceof javafx.scene.control.DialogPane));
        raizes.forEach(Tema::estilizar);
    }

    static void aplicar(Scene cena) {
        aplicar(cena.getRoot());
    }

    static void aplicar(Dialog<?> dialogo) {
        aplicar(dialogo.getDialogPane());
    }

    static synchronized void aplicar(Parent raiz) {
        if (!raizes.contains(raiz)) {
            raizes.add(raiz);
        }
        estilizar(raiz);
    }

    private static void estilizar(Parent raiz) {
        raiz.getStylesheets().setAll(
                Tema.class.getResource("estilo.css").toExternalForm(),
                Tema.class.getResource(atual().arquivo).toExternalForm());
    }
}
