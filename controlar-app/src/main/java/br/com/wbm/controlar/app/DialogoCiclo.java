package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.ConfiguracaoCiclo;
import br.com.wbm.controlar.core.NumeroSerie;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Pede o que o ciclo precisa antes de começar (ERS RF15, RF23): operador, nº de série
 * de cada válvula (só as preenchidas entram no ciclo), duração e pasta dos relatórios.
 */
final class DialogoCiclo extends Dialog<ConfiguracaoCiclo> {
    static final ButtonType INICIAR = new ButtonType("Iniciar ciclo", ButtonBar.ButtonData.OK_DONE);

    final TextField operador = new TextField();
    final Spinner<Integer> minutos = new Spinner<>(1, 24 * 60, 60);
    final CheckBox semDuracao = new CheckBox("Até eu encerrar");
    final TextField pasta = new TextField();
    final Map<Integer, TextField> series = new LinkedHashMap<>();
    private final Label erro = new Label();

    DialogoCiclo(Window dono, int quantidade, Map<Integer, String> seriesAtuais, String ultimoOperador, Path ultimaPasta) {
        if (dono != null) {
            initOwner(dono);
        }
        setTitle("Iniciar ciclo de monitoramento");
        setHeaderText("Quem conduz o ciclo, quais válvulas entram e onde salvar os relatórios.\n"
                + "Só as válvulas com nº de série preenchido entram no ciclo.");

        operador.setText(ultimoOperador == null ? "" : ultimoOperador);
        operador.setPromptText("Nome do operador");
        minutos.setEditable(true);
        minutos.setPrefWidth(100);
        minutos.disableProperty().bind(semDuracao.selectedProperty());
        pasta.setText(ultimaPasta.toString());
        HBox.setHgrow(pasta, Priority.ALWAYS);
        Button escolher = new Button("Escolher…");
        escolher.setOnAction(e -> escolherPasta());

        GridPane geral = new GridPane();
        geral.setHgap(10);
        geral.setVgap(8);
        geral.addRow(0, new Label("Operador"), operador);
        geral.addRow(1, new Label("Duração (min)"), new HBox(12, minutos, semDuracao));
        geral.addRow(2, new Label("Pasta dos relatórios"), new HBox(6, pasta, escolher));
        GridPane.setHgrow(operador, Priority.ALWAYS);

        GridPane valvulas = new GridPane();
        valvulas.setHgap(10);
        valvulas.setVgap(6);
        for (int no = 1; no <= quantidade; no++) {
            TextField ns = new TextField(seriesAtuais.getOrDefault(no, ""));
            ns.setPromptText("0000");
            ns.setPrefColumnCount(4);
            ns.setMaxWidth(64);
            ns.setTextFormatter(new TextFormatter<String>(m -> NumeroSerie.parcialValido(m.getControlNewText()) ? m : null));
            series.put(no, ns);
            Label rotulo = new Label("V" + no);
            rotulo.setMinWidth(30);
            HBox par = new HBox(6, rotulo, ns);
            par.setAlignment(Pos.CENTER_LEFT);
            valvulas.add(par, (no - 1) % 5, (no - 1) / 5);
        }

        erro.getStyleClass().add("dialogo-erro");
        erro.setWrapText(true);
        Label tituloValvulas = new Label("Nº de série por válvula (4 dígitos)");
        tituloValvulas.getStyleClass().add("config-titulo");
        VBox conteudo = new VBox(12, geral, tituloValvulas, valvulas, erro);
        conteudo.setPadding(new Insets(8, 4, 0, 4));
        conteudo.setPrefWidth(620);
        getDialogPane().setContent(conteudo);
        getDialogPane().getButtonTypes().setAll(INICIAR, ButtonType.CANCEL);
        getDialogPane().getStylesheets().add(getClass().getResource("estilo.css").toExternalForm());

        // Valida antes de fechar: com erro, o diálogo fica aberto e mostra o motivo.
        getDialogPane().lookupButton(INICIAR).addEventFilter(ActionEvent.ACTION, e -> {
            try {
                montar();
                erro.setText("");
            } catch (IllegalArgumentException ex) {
                erro.setText(ex.getMessage());
                e.consume();
            }
        });
        setResultConverter(b -> b == INICIAR ? montar() : null);
    }

    ConfiguracaoCiclo montar() {
        Map<Integer, NumeroSerie> escolhidas = new LinkedHashMap<>();
        for (Map.Entry<Integer, TextField> e : series.entrySet()) {
            String t = e.getValue().getText().strip();
            if (t.isEmpty()) {
                continue;
            }
            NumeroSerie ns = NumeroSerie.ler(t).orElseThrow(() ->
                    new IllegalArgumentException("Válvula " + e.getKey() + ": o nº de série precisa de 4 dígitos (ex.: 0042)."));
            escolhidas.put(e.getKey(), ns);
        }
        String caminho = pasta.getText().strip();
        if (caminho.isEmpty()) {
            throw new IllegalArgumentException("Escolha a pasta dos relatórios.");
        }
        Optional<Duration> duracao = semDuracao.isSelected() ? Optional.empty() : Optional.of(Duration.ofMinutes(lerMinutos()));
        return new ConfiguracaoCiclo(operador.getText(), escolhidas, duracao, Path.of(caminho));
    }

    private int lerMinutos() {
        try {
            int v = Integer.parseInt(minutos.getEditor().getText().strip());
            minutos.getValueFactory().setValue(v);
        } catch (NumberFormatException e) {
            minutos.getEditor().setText(String.valueOf(minutos.getValue()));
        }
        return minutos.getValue();
    }

    private void escolherPasta() {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Pasta dos relatórios");
        File atual = new File(pasta.getText());
        if (atual.isDirectory()) {
            dc.setInitialDirectory(atual);
        }
        File escolhida = dc.showDialog(getDialogPane().getScene().getWindow());
        if (escolhida != null) {
            pasta.setText(escolhida.getAbsolutePath());
        }
    }

    /** Documentos/ControlAR Monitor quando existe a pasta Documentos; senão, a pasta do usuário. */
    static Path pastaPadrao() {
        Path casa = Path.of(System.getProperty("user.home"));
        for (String nome : new String[]{"Documents", "Documentos"}) {
            if (Files.isDirectory(casa.resolve(nome))) {
                return casa.resolve(nome).resolve("ControlAR Monitor");
            }
        }
        return casa.resolve("ControlAR Monitor");
    }
}
