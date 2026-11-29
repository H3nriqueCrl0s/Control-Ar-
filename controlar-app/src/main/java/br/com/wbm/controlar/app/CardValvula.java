package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.CategoriaErro;
import br.com.wbm.controlar.core.CodigosErro;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.Varredura;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Card de uma válvula na Home (RF09 a RF11, RF13). Só deve ser mexido na thread do JavaFX. */
final class CardValvula extends VBox {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final String[] ESTADOS = {"card-ok", "card-erro", "card-semcom", "card-simulacao",
            "card-manual", "card-semresposta", "card-aguardando"};

    private final Label titulo = new Label();
    private final Label serie = new Label("NS ----");
    private final Label setpoint = valor();
    private final Label posicao = valor();
    private final Label temperatura = valor();
    private final Label erro = new Label("Aguardando leitura");
    private final Label rodape = new Label("");

    CardValvula(int no) {
        getStyleClass().addAll("card", "card-aguardando");
        setPadding(new Insets(10));
        setSpacing(6);
        setPrefWidth(200);
        titulo.setText("Válvula " + no);
        titulo.getStyleClass().add("card-titulo");
        serie.getStyleClass().add("card-serie");
        erro.getStyleClass().add("card-erro-texto");
        erro.setWrapText(true);
        erro.setPrefWidth(176);
        erro.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        rodape.getStyleClass().add("card-rodape");

        GridPane grade = new GridPane();
        grade.setHgap(12);
        grade.setVgap(2);
        grade.addRow(0, rotulo("Setpoint"), setpoint);
        grade.addRow(1, rotulo("Posição"), posicao);
        grade.addRow(2, rotulo("Temperatura"), temperatura);
        getChildren().addAll(titulo, serie, grade, erro, rodape);
    }

    void definirSerie(String numeroSerie) {
        serie.setText("NS " + (numeroSerie == null || numeroSerie.isBlank() ? "----" : numeroSerie));
    }

    void atualizar(Varredura v, int no) {
        if (!v.sucesso()) {
            marcar("card-semresposta");
            erro.setText("Sem resposta do mestre (" + v.resultado().rotulo() + ")");
            rodape.setText(HORA.format(v.horario()) + " · " + v.tempoRespostaMs() + " ms");
            return;
        }
        LeituraValvula l = v.valvula(no).orElse(null);
        if (l == null) {
            return;
        }
        setpoint.setText(l.emStandby() ? "standby" : l.setpoint() + " %");
        posicao.setText(l.posicao() + " %");
        temperatura.setText(l.temperatura() + " °C");
        erro.setText(l.erro() + " · " + CodigosErro.descrever(l.erro()));
        rodape.setText(HORA.format(v.horario()) + " · " + v.tempoRespostaMs() + " ms");
        marcar(classe(l.categoriaErro()));
    }

    private static String classe(CategoriaErro c) {
        return switch (c) {
            case OK -> "card-ok";
            case ERRO_VALVULA, DESCONHECIDO -> "card-erro";
            case SEM_COMUNICACAO -> "card-semcom";
            case SIMULACAO -> "card-simulacao";
            case MANUAL_LOCAL -> "card-manual";
        };
    }

    private void marcar(String estado) {
        getStyleClass().removeAll(ESTADOS);
        getStyleClass().add(estado);
    }

    private static Label rotulo(String t) {
        Label l = new Label(t);
        l.getStyleClass().add("card-rotulo");
        return l;
    }

    private static Label valor() {
        Label l = new Label("--");
        l.getStyleClass().add("card-valor");
        return l;
    }
}
