package br.com.wbm.controlar.app;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** "Log de Eventos": o que aconteceu na sessão, o mais novo em cima. Só na tela, não vai para arquivo. */
final class LogEventos extends VBox {
    enum Tipo { OK, ERRO, ALERTA, INFO }

    record Evento(Instant horario, Integer valvula, String texto, String valor, Tipo tipo) {
    }

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final int MAXIMO = 1000;

    final ObservableList<Evento> eventos = FXCollections.observableArrayList();

    LogEventos() {
        getStyleClass().add("painel");
        setSpacing(10);
        Label titulo = new Label("Log de Eventos");
        titulo.getStyleClass().add("painel-titulo");
        Button limpar = new Button("Limpar");
        limpar.getStyleClass().add("botao-limpar");
        limpar.setOnAction(e -> eventos.clear());
        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        HBox topo = new HBox(titulo, espaco, limpar);
        topo.setAlignment(Pos.CENTER_LEFT);

        TableView<Evento> tabela = new TableView<>(eventos);
        tabela.getStyleClass().add("tabela-log");
        tabela.setPlaceholder(new Label("Nenhum evento ainda"));
        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<Evento, String> hora = new TableColumn<>("Horário");
        hora.setCellValueFactory(c -> new ReadOnlyStringWrapper(HORA.format(c.getValue().horario())));
        hora.setPrefWidth(80);
        TableColumn<Evento, String> valvula = new TableColumn<>("Válvula");
        valvula.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().valvula() == null ? "-" : "%02d".formatted(c.getValue().valvula())));
        valvula.setPrefWidth(64);
        TableColumn<Evento, Evento> evento = new TableColumn<>("Evento");
        evento.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        evento.setCellFactory(c -> new TableCell<>() {
            private final Label ponto = new Label("●");

            @Override
            protected void updateItem(Evento item, boolean vazio) {
                super.updateItem(item, vazio);
                if (vazio || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                ponto.getStyleClass().setAll("label", "ponto", switch (item.tipo()) {
                    case OK -> "ponto-ok";
                    case ERRO -> "ponto-erro";
                    case ALERTA -> "ponto-alerta";
                    case INFO -> "ponto-desligado";
                });
                setGraphic(ponto);
                setText(item.texto());
            }
        });
        evento.setPrefWidth(240);
        TableColumn<Evento, String> valor = new TableColumn<>("Valor");
        valor.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().valor()));
        valor.setPrefWidth(90);
        tabela.getColumns().setAll(java.util.List.of(hora, valvula, evento, valor));
        VBox.setVgrow(tabela, Priority.ALWAYS);
        getChildren().addAll(topo, tabela);
    }

    void registrar(Integer valvula, String texto, String valor, Tipo tipo) {
        eventos.add(0, new Evento(Instant.now(), valvula, texto, valor == null ? "-" : valor, tipo));
        if (eventos.size() > MAXIMO) {
            eventos.remove(MAXIMO, eventos.size());
        }
    }
}
