package br.com.wbm.controlar.app;

import br.com.wbm.controlar.comms.FonteModbusRtu;
import br.com.wbm.controlar.comms.FonteSimulada;
import br.com.wbm.controlar.comms.PortasSeriais;
import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.EstadoConexao;
import br.com.wbm.controlar.core.FonteDeDados;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.ServicoLeitura;
import br.com.wbm.controlar.core.Varredura;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Home do ControlAR Monitor: barra de conexão, cards das válvulas e barra de estado.
 * Versão inicial da Etapa 3; a Etapa 4 acrescenta configuração avançada e o diálogo de ciclo.
 */
public final class JanelaPrincipal extends Application {
    static final String SIMULADOR = "Simulador (sem hardware)";

    private final ComboBox<String> porta = new ComboBox<>();
    private final ComboBox<Integer> baud = new ComboBox<>();
    private final TextField deviceId = new TextField("201");
    private final Spinner<Integer> quantidade = new Spinner<>(1, 20, 20);
    private final Button conectar = new Button("Conectar");
    private final Label estado = new Label(EstadoConexao.DESCONECTADO.rotulo());
    private final Label ultima = new Label("");
    private final FlowPane grade = new FlowPane(12, 12);
    private final List<CardValvula> cards = new ArrayList<>();

    private MapaRegistradores mapa;
    private ServicoLeitura servico;

    @Override
    public void start(Stage palco) {
        try {
            mapa = MapaRegistradores.localizar();
        } catch (IOException | IllegalArgumentException e) {
            erro("Mapa de registradores inválido", e.getMessage());
            mapa = MapaRegistradores.padrao();
        }

        baud.getItems().setAll(ConfiguracaoSerial.BAUD_RATES);
        baud.setValue(19200);
        deviceId.setPrefColumnCount(4);
        quantidade.setPrefWidth(80);
        atualizarPortas();
        if (Boolean.getBoolean("controlar.simulador") || "simulada".equalsIgnoreCase(System.getProperty("fonte"))) {
            porta.setValue(SIMULADOR);
        }
        Button atualizar = new Button("↻");
        atualizar.setOnAction(e -> atualizarPortas());
        conectar.setDefaultButton(true);
        conectar.setOnAction(e -> alternarConexao());

        HBox barra = new HBox(8,
                new Label("Porta"), porta, atualizar,
                new Label("BaudRate"), baud,
                new Label("Device ID"), deviceId,
                new Label("Válvulas"), quantidade,
                conectar);
        barra.setAlignment(Pos.CENTER_LEFT);
        barra.setPadding(new Insets(10));
        barra.getStyleClass().add("barra-conexao");

        grade.setPadding(new Insets(12));
        ScrollPane rolagem = new ScrollPane(grade);
        rolagem.setFitToWidth(true);
        montarCards(quantidade.getValue());
        quantidade.valueProperty().addListener((o, a, n) -> {
            if (servico == null) {
                montarCards(n);
            }
        });

        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        Label infoMapa = new Label("Mapa " + mapa.versao() + " · v" + Versao.atual());
        infoMapa.getStyleClass().add("barra-estado-info");
        HBox rodape = new HBox(16, estado, ultima, espaco, infoMapa);
        rodape.setPadding(new Insets(6, 10, 6, 10));
        rodape.getStyleClass().add("barra-estado");

        BorderPane raiz = new BorderPane(rolagem, barra, null, rodape, null);
        Scene cena = new Scene(raiz, 1100, 720);
        cena.getStylesheets().add(getClass().getResource("estilo.css").toExternalForm());
        palco.setTitle("ControlAR Monitor " + Versao.atual());
        palco.setScene(cena);
        palco.show();
        if (Boolean.getBoolean("controlar.autoconectar")) {
            Platform.runLater(this::alternarConexao); // demonstração: conecta ao abrir
        }
    }

    private void atualizarPortas() {
        String atual = porta.getValue();
        porta.getItems().setAll(SIMULADOR);
        PortasSeriais.listar().forEach(p -> porta.getItems().add(p.nome()));
        porta.setValue(atual != null && porta.getItems().contains(atual)
                ? atual
                : porta.getItems().size() > 1 ? porta.getItems().get(1) : SIMULADOR);
    }

    private void montarCards(int n) {
        cards.clear();
        for (int no = 1; no <= n; no++) {
            cards.add(new CardValvula(no));
        }
        grade.getChildren().setAll(cards);
    }

    private void alternarConexao() {
        if (servico != null) {
            servico.parar();
            servico = null;
            habilitarCampos(true);
            conectar.setText("Conectar");
            return;
        }
        FonteDeDados fonte;
        ConfiguracaoSerial cfg;
        try {
            int id = Integer.parseInt(deviceId.getText().trim());
            cfg = ConfiguracaoSerial.padrao(porta.getValue()).comBaudRate(baud.getValue()).comDeviceId(id);
        } catch (NumberFormatException e) {
            erro("Device ID inválido", "Digite um número de 1 a 247.");
            return;
        } catch (IllegalArgumentException | NullPointerException e) {
            erro("Configuração inválida", e.getMessage());
            return;
        }
        fonte = SIMULADOR.equals(cfg.porta()) ? new FonteSimulada() : new FonteModbusRtu(cfg, mapa);
        montarCards(quantidade.getValue());
        servico = new ServicoLeitura(fonte, quantidade.getValue(), Duration.ofMillis(cfg.intervaloMs()),
                new ServicoLeitura.Ouvinte() {
                    @Override
                    public void aoLerVarredura(Varredura v) {
                        Platform.runLater(() -> mostrar(v));
                    }

                    @Override
                    public void aoMudarEstado(EstadoConexao e, String detalhe) {
                        Platform.runLater(() -> mostrarEstado(e, detalhe));
                    }
                });
        habilitarCampos(false);
        conectar.setText("Desconectar");
        servico.iniciar();
    }

    private void mostrar(Varredura v) {
        for (int i = 0; i < cards.size(); i++) {
            cards.get(i).atualizar(v, i + 1);
        }
        ultima.setText(v.sucesso()
                ? "Última leitura: " + v.tempoRespostaMs() + " ms"
                : "Falha: " + v.detalhe());
    }

    private void mostrarEstado(EstadoConexao e, String detalhe) {
        estado.setText(e.rotulo() + (detalhe == null || detalhe.isBlank() ? "" : " · " + detalhe));
        estado.getStyleClass().removeAll("estado-ok", "estado-alerta");
        estado.getStyleClass().add(e == EstadoConexao.CONECTADO ? "estado-ok" : "estado-alerta");
    }

    private void habilitarCampos(boolean habilitar) {
        porta.setDisable(!habilitar);
        baud.setDisable(!habilitar);
        deviceId.setDisable(!habilitar);
        quantidade.setDisable(!habilitar);
    }

    private static void erro(String titulo, String mensagem) {
        Alert a = new Alert(Alert.AlertType.ERROR, mensagem);
        a.setHeaderText(titulo);
        a.showAndWait();
    }

    @Override
    public void stop() {
        if (servico != null) {
            servico.parar();
        }
    }
}
