package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.ComandoSetpoint;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

/** "Controle da Válvula": escolhe a válvula, o setpoint (com atalhos) e envia (ERS RF25). */
final class PainelControle extends VBox {
    final ComboBox<Integer> valvula = new ComboBox<>();
    final TextField valor = new TextField("50");
    final Button enviar = new Button("Enviar Setpoint");
    private final Label ponto = new Label("●");
    private final Label status = new Label("");
    private final Label dica = new Label();
    private final ToggleGroup atalhos = new ToggleGroup();

    PainelControle(BiConsumer<Integer, String> aoEnviar, IntConsumer aoEscolherValvula) {
        getStyleClass().add("painel");
        setSpacing(10);
        Label titulo = new Label("Controle da Válvula");
        titulo.getStyleClass().add("painel-titulo");

        valvula.setCellFactory(l -> celula());
        valvula.setButtonCell(celula());
        valvula.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(valvula, Priority.ALWAYS);
        valvula.valueProperty().addListener((o, a, n) -> {
            if (n != null) {
                aoEscolherValvula.accept(n);
            }
        });
        ponto.getStyleClass().addAll("ponto", "ponto-desligado");
        HBox linhaValvula = new HBox(10, valvula, ponto, status);
        linhaValvula.setAlignment(Pos.CENTER_LEFT);

        valor.getStyleClass().add("setpoint-grande");
        valor.setPrefColumnCount(4);
        valor.setTextFormatter(new TextFormatter<String>(m -> m.getControlNewText().matches("\\d{0,3}") ? m : null));
        HBox.setHgrow(valor, Priority.ALWAYS);
        valor.setMaxWidth(Double.MAX_VALUE);
        Label pct = new Label("%");
        pct.getStyleClass().add("painel-titulo");
        HBox linhaValor = new HBox(8, valor, pct);
        linhaValor.setAlignment(Pos.CENTER_LEFT);

        GridPane grade = new GridPane();
        grade.setHgap(6);
        grade.setVgap(6);
        String[][] botoes = {{"25%", "25"}, {"50%", "50"}, {"75%", "75"}, {"100%", "100"},
                {"Standby", "150"}, {"Reset erros", "199"}};
        for (int i = 0; i < botoes.length; i++) {
            ToggleButton b = new ToggleButton(botoes[i][0]);
            String v = botoes[i][1];
            b.setUserData(v);
            b.setToggleGroup(atalhos);
            b.getStyleClass().add("atalho");
            b.setMaxWidth(Double.MAX_VALUE);
            GridPane.setHgrow(b, Priority.ALWAYS);
            b.setOnAction(e -> valor.setText(v));
            if (i < 4) {
                grade.add(b, i, 0);
            } else {
                grade.add(b, (i - 4) * 2, 1, 2, 1);
            }
        }
        valor.textProperty().addListener((o, a, n) -> atualizarDica(n));
        atualizarDica(valor.getText());
        dica.getStyleClass().add("dica-setpoint");
        dica.setWrapText(true);

        enviar.getStyleClass().add("botao-acento");
        enviar.setMaxWidth(Double.MAX_VALUE);
        enviar.setOnAction(e -> {
            if (valvula.getValue() != null) {
                aoEnviar.accept(valvula.getValue(), valor.getText());
            }
        });
        valor.setOnAction(e -> enviar.fire());

        setMinHeight(Region.USE_PREF_SIZE);
        getChildren().addAll(titulo, linhaValvula, rotulo("Setpoint"), linhaValor, grade, dica, enviar);
        definirHabilitado(false);
    }

    void definirQuantidade(int n) {
        Integer atual = valvula.getValue();
        valvula.getItems().clear();
        for (int i = 1; i <= n; i++) {
            valvula.getItems().add(i);
        }
        valvula.setValue(atual != null && atual <= n ? atual : 1);
    }

    void selecionar(int no) {
        valvula.setValue(no);
    }

    void definirHabilitado(boolean habilitado) {
        enviar.setDisable(!habilitado);
    }

    void mostrarStatus(String texto, String tipo) {
        status.setText(texto);
        status.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta", "texto-desligado");
        status.getStyleClass().add("texto-" + tipo);
        ponto.getStyleClass().removeAll("ponto-ok", "ponto-erro", "ponto-alerta", "ponto-desligado");
        ponto.getStyleClass().add("ponto-" + tipo);
    }

    private void atualizarDica(String texto) {
        atalhos.getToggles().forEach(t -> t.setSelected(texto.equals(t.getUserData())));
        try {
            int v = Integer.parseInt(texto);
            dica.setText(ComandoSetpoint.valido(v)
                    ? "Vai enviar " + ComandoSetpoint.descrever(v) + "."
                    : "Use 1 a 100, 150 (standby), 199 (reset de erros) ou 250 (reset do erro 6).");
        } catch (NumberFormatException e) {
            dica.setText("Digite o setpoint ou use um atalho.");
        }
    }

    private static ListCell<Integer> celula() {
        return new ListCell<>() {
            @Override
            protected void updateItem(Integer item, boolean vazio) {
                super.updateItem(item, vazio);
                setText(vazio || item == null ? "" : "Válvula %02d".formatted(item));
            }
        };
    }

    private static Label rotulo(String t) {
        Label l = new Label(t);
        l.getStyleClass().add("rotulo-campo");
        return l;
    }
}
