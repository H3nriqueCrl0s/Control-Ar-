package br.com.wbm.controlar.app;

import br.com.wbm.controlar.comms.FonteModbusRtu;
import br.com.wbm.controlar.comms.FonteSimulada;
import br.com.wbm.controlar.comms.PortasSeriais;
import br.com.wbm.controlar.core.CategoriaErro;
import br.com.wbm.controlar.core.ComandoSetpoint;
import br.com.wbm.controlar.core.ConfiguracaoCiclo;
import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.GeradorRelatorios;
import br.com.wbm.controlar.core.RegistroCiclo;
import br.com.wbm.controlar.core.RelatorioTxt;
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
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Janela do ControlAR Monitor: barra de conexão, abas Home e Configuração avançada, barra de estado.
 * Toda leitura roda no {@link ServicoLeitura}; aqui só se atualiza a tela (thread do JavaFX).
 */
public final class JanelaPrincipal extends Application {
    static final String SIMULADOR = "Simulador (sem hardware)";

    final ComboBox<String> porta = new ComboBox<>();
    final ComboBox<Integer> baud = new ComboBox<>();
    final TextField deviceId = new TextField("201");
    final Spinner<Integer> quantidade = new Spinner<>(1, 20, 20);
    final Button conectar = new Button("Conectar");
    final Button ciclo = new Button("Iniciar ciclo");
    final TabPane abas = new TabPane();
    private final Button atualizarPortas = new Button("↻");
    private final Label estado = new Label(EstadoConexao.DESCONECTADO.rotulo());
    private final Label resumo = new Label("");
    private final Label ultima = new Label("");
    private final Label infoCiclo = new Label("");
    private final FlowPane grade = new FlowPane(12, 12);
    private final List<CardValvula> cards = new ArrayList<>();
    private final Map<Integer, String> series = new HashMap<>();

    PainelConfiguracao configuracao;
    Scene cena;
    private MapaRegistradores mapa;
    private ServicoLeitura servico;
    private FonteSimulada simulador;
    private String detalheConexao = "";
    private ConfiguracaoSerial cfgAtual;
    private String descricaoFonte = "";
    RegistroCiclo cicloAtual;
    Alert ultimoAviso;
    private String ultimoOperador = "";
    private Path ultimaPasta = DialogoCiclo.pastaPadrao();

    @Override
    public void start(Stage palco) {
        try {
            mapa = MapaRegistradores.localizar();
        } catch (IOException | IllegalArgumentException e) {
            erro("Mapa de registradores inválido", e.getMessage() + "\nUsando o mapa padrão.");
            mapa = MapaRegistradores.padrao();
        }
        configuracao = new PainelConfiguracao(mapa,
                chance -> { if (simulador != null) simulador.definirChanceTimeout(chance); },
                desligado -> { if (simulador != null) simulador.definirMestreDesligado(desligado); });

        baud.getItems().setAll(ConfiguracaoSerial.BAUD_RATES);
        baud.setValue(19200);
        deviceId.setPrefColumnCount(4);
        deviceId.setTextFormatter(new TextFormatter<String>(m -> m.getControlNewText().matches("\\d{0,3}") ? m : null));
        quantidade.setPrefWidth(80);
        quantidade.setEditable(true);
        listarPortas();
        if (Boolean.getBoolean("controlar.simulador") || "simulada".equalsIgnoreCase(System.getProperty("fonte"))) {
            porta.setValue(SIMULADOR);
        }
        atualizarPortas.setOnAction(e -> listarPortas());
        conectar.setDefaultButton(true);
        conectar.setOnAction(e -> alternarConexao());
        ciclo.setDisable(true);
        ciclo.getStyleClass().add("botao-ciclo");
        ciclo.setOnAction(e -> {
            if (cicloAtual == null) {
                abrirDialogoCiclo();
            } else {
                encerrarCiclo(RegistroCiclo.MotivoFim.ENCERRADO_PELO_OPERADOR);
            }
        });

        HBox barra = new HBox(8,
                new Label("Porta"), porta, atualizarPortas,
                new Label("BaudRate"), baud,
                new Label("Device ID"), deviceId,
                new Label("Válvulas"), quantidade,
                conectar, ciclo);
        barra.setAlignment(Pos.CENTER_LEFT);
        barra.setPadding(new Insets(10));
        barra.getStyleClass().add("barra-conexao");

        grade.setPadding(new Insets(12));
        grade.setRowValignment(javafx.geometry.VPos.TOP);
        ScrollPane rolagem = new ScrollPane(grade);
        rolagem.setFitToWidth(true);
        montarCards(quantidade.getValue());
        quantidade.valueProperty().addListener((o, a, n) -> {
            if (servico == null) {
                montarCards(n);
            }
        });

        infoCiclo.setMaxWidth(Double.MAX_VALUE);
        infoCiclo.setVisible(false);
        infoCiclo.managedProperty().bind(infoCiclo.visibleProperty());
        javafx.scene.layout.VBox.setVgrow(rolagem, Priority.ALWAYS);
        Tab home = new Tab("Home", new javafx.scene.layout.VBox(infoCiclo, rolagem));
        Tab avancada = new Tab("Configuração avançada", configuracao);
        abas.getTabs().setAll(home, avancada);
        abas.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        Label infoMapa = new Label("Mapa " + mapa.versao() + " · v" + Versao.atual());
        infoMapa.getStyleClass().add("barra-estado-info");
        estado.getStyleClass().add("estado-desligado");
        infoCiclo.getStyleClass().add("info-ciclo");
        HBox rodape = new HBox(16, estado, resumo, ultima, espaco, infoMapa);
        rodape.setAlignment(Pos.CENTER_LEFT);
        rodape.setPadding(new Insets(6, 10, 6, 10));
        rodape.getStyleClass().add("barra-estado");

        BorderPane raiz = new BorderPane(abas, barra, null, rodape, null);
        cena = new Scene(raiz, 1100, 720);
        cena.getStylesheets().add(getClass().getResource("estilo.css").toExternalForm());
        palco.setTitle("ControlAR Monitor " + Versao.atual());
        palco.setScene(cena);
        palco.show();
        if (Boolean.getBoolean("controlar.autoconectar")) {
            Platform.runLater(this::alternarConexao); // demonstração: conecta ao abrir
        }
    }

    private void listarPortas() {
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
            int este = no;
            cards.add(new CardValvula(no, series.get(no), s -> series.put(este, s), this::enviarSetpoint));
        }
        grade.getChildren().setAll(cards);
        resumo.setText("");
    }

    void alternarConexao() {
        if (servico != null) {
            if (cicloAtual != null) {
                encerrarCiclo(RegistroCiclo.MotivoFim.CONEXAO_ENCERRADA);
            }
            ciclo.setDisable(true);
            servico.parar();
            servico = null;
            simulador = null;
            cards.forEach(CardValvula::limpar);
            habilitarCampos(true);
            conectar.setText("Conectar");
            return;
        }
        ConfiguracaoSerial cfg;
        try {
            String id = deviceId.getText().strip();
            if (id.isEmpty()) {
                throw new IllegalArgumentException("Digite o Device ID do mestre (1 a 247).");
            }
            if (porta.getValue() == null) {
                throw new IllegalArgumentException("Escolha uma porta.");
            }
            cfg = configuracao.montar(porta.getValue(), baud.getValue(), Integer.parseInt(id));
        } catch (IllegalArgumentException e) {
            erro("Configuração inválida", e.getMessage());
            return;
        }
        cfgAtual = cfg;
        FonteDeDados fonte;
        if (SIMULADOR.equals(cfg.porta())) {
            simulador = new FonteSimulada();
            simulador.definirChanceTimeout(configuracao.chanceFalhas());
            simulador.definirMestreDesligado(configuracao.mestreDesligado.isSelected());
            fonte = simulador;
        } else {
            fonte = new FonteModbusRtu(cfg, mapa);
        }
        descricaoFonte = SIMULADOR.equals(cfg.porta()) ? SIMULADOR + ", ID " + cfg.deviceId() : cfg.descricao();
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
        cards.forEach(c -> c.definirComandoHabilitado(true));
        conectar.setText("Desconectar");
        ciclo.setDisable(false);
        servico.iniciar();
    }

    /** Confirma com o operador e manda o setpoint pela thread de leitura. */
    private void enviarSetpoint(CardValvula card, String digitado) {
        ServicoLeitura s = servico;
        if (s == null) {
            return;
        }
        int valor;
        try {
            valor = Integer.parseInt(digitado.strip());
            ComandoSetpoint.validar(card.no(), valor);
        } catch (IllegalArgumentException e) {
            erro("Setpoint inválido", e instanceof NumberFormatException
                    ? "Digite o setpoint: 1 a 100, 150 (standby), 199 (reset de erros) ou 250 (reset do erro 6)."
                    : e.getMessage());
            return;
        }
        String texto = "Válvula " + card.no() + ": enviar setpoint " + ComandoSetpoint.descrever(valor)
                + "?\n\nO mestre ID " + cfgAtual.deviceId() + " recebe o valor no registrador "
                + ComandoSetpoint.registrador(card.no()) + " e manda para a válvula pelo LoRa.";
        if (card.categoriaAtual() == CategoriaErro.SIMULACAO) {
            texto += "\n\nAtenção: o mestre está em SIMULAÇÃO e ignora setpoint vindo do Modbus.";
        }
        ButtonType enviarBt = new ButtonType("Enviar", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelarBt = new ButtonType("Cancelar", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirma = new Alert(Alert.AlertType.CONFIRMATION, texto, enviarBt, cancelarBt);
        confirma.setHeaderText("Confirmar envio de setpoint");
        confirma.initOwner(cena.getWindow());
        if (confirma.showAndWait().orElse(cancelarBt) != enviarBt || servico != s) {
            return;
        }
        card.mostrarEnviando(valor);
        RegistroCiclo cicloNoEnvio = cicloAtual;
        s.enviarSetpoint(card.no(), valor).whenComplete((ok, erro) -> Platform.runLater(() -> {
            Instant agora = Instant.now();
            Throwable causa = erro instanceof java.util.concurrent.CompletionException ? erro.getCause() : erro;
            String detalhe = causa == null ? "" : causa.getMessage();
            card.mostrarComando(valor, agora, causa == null, detalhe);
            if (cicloNoEnvio != null) {
                cicloNoEnvio.registrarComando(new RegistroCiclo.Comando(agora, card.no(), valor, causa == null, detalhe));
            }
        }));
    }

    private void mostrar(Varredura v) {
        if (servico == null) {
            return; // leitura que chegou depois de desconectar
        }
        cards.forEach(c -> c.atualizar(v));
        if (cicloAtual != null) {
            cicloAtual.registrar(v);
            mostrarCiclo(v.horario());
            if (cicloAtual.duracaoAtingida(v.horario())) {
                encerrarCiclo(RegistroCiclo.MotivoFim.DURACAO_ATINGIDA);
            }
        }
        if (servico.estado() == EstadoConexao.CONECTADO) {
            // Porta aberta não basta: o estado mostra também se o mestre está respondendo.
            estado.setText(v.sucesso() ? "Conectado · " + detalheConexao : "Conectado · mestre não responde");
            marcarEstado(v.sucesso() ? "estado-ok" : "estado-alerta");
        }
        if (!v.sucesso()) {
            resumo.setText("");
            ultima.setText(CardValvula.textoFalha(v.resultado()));
            ultima.getStyleClass().setAll("label", "estado-alerta");
            return;
        }
        long ok = cards.stream().filter(c -> c.categoriaAtual() == CategoriaErro.OK).count();
        long semCom = cards.stream().filter(c -> c.categoriaAtual() == CategoriaErro.SEM_COMUNICACAO).count();
        long comErro = cards.size() - ok - semCom;
        resumo.setText(ok + " ok · " + comErro + " erro/aviso · " + semCom + " sem comunicação");
        ultima.setText("Última leitura " + v.tempoRespostaMs() + " ms");
        ultima.getStyleClass().setAll("label");
    }

    private void abrirDialogoCiclo() {
        DialogoCiclo d = new DialogoCiclo(cena.getWindow(), cards.size(), series, ultimoOperador, ultimaPasta);
        d.showAndWait().ifPresent(this::iniciarCiclo);
    }

    /** Começa a gravar as leituras para os relatórios. */
    void iniciarCiclo(ConfiguracaoCiclo c) {
        if (servico == null || cicloAtual != null) {
            return;
        }
        ultimoOperador = c.operador();
        ultimaPasta = c.pasta();
        cicloAtual = new RegistroCiclo(c, Instant.now());
        for (CardValvula card : cards) {
            var ns = c.series().get(card.no());
            series.put(card.no(), ns == null ? "" : ns.valor());
            card.definirSerie(ns == null ? "" : ns.valor());
            card.definirSerieEditavel(false);
            card.marcarNoCiclo(ns != null);
        }
        ciclo.setText("Encerrar ciclo");
        infoCiclo.setVisible(true);
        mostrarCiclo(cicloAtual.inicio());
    }

    private void mostrarCiclo(Instant agora) {
        RegistroCiclo c = cicloAtual;
        String total = c.configuracao().duracao().map(JanelaPrincipal::relogio).orElse("sem limite");
        infoCiclo.setText("Ciclo em andamento: " + relogio(c.decorrido(agora)) + " de " + total + " · "
                + c.configuracao().series().size() + " válvula(s) · " + c.totalVarreduras() + " leituras gravadas · operador "
                + c.configuracao().operador() + " · relatórios em " + c.configuracao().pasta());
    }

    private static String relogio(Duration d) {
        long s = Math.max(0, d.toSeconds());
        return s >= 3600 ? "%d:%02d:%02d".formatted(s / 3600, s / 60 % 60, s % 60) : "%02d:%02d".formatted(s / 60, s % 60);
    }

    /** Fecha o ciclo e grava um .txt por válvula (ERS RF22, RF24). */
    void encerrarCiclo(RegistroCiclo.MotivoFim motivo) {
        RegistroCiclo c = cicloAtual;
        if (c == null) {
            return;
        }
        cicloAtual = null;
        c.finalizar(Instant.now(), motivo);
        for (CardValvula card : cards) {
            card.definirSerieEditavel(true);
            card.marcarNoCiclo(false);
        }
        ciclo.setText("Iniciar ciclo");
        infoCiclo.setText("");
        infoCiclo.setVisible(false);
        try {
            List<Path> arquivos = GeradorRelatorios.gravar(c, contexto());
            StringBuilder lista = new StringBuilder();
            arquivos.forEach(a -> lista.append(a.getFileName()).append('\n'));
            aviso(Alert.AlertType.INFORMATION, "Ciclo encerrado: " + motivo.texto(),
                    arquivos.size() + " relatório(s) salvo(s) em\n" + c.configuracao().pasta() + "\n\n" + lista);
        } catch (IOException | RuntimeException e) {
            aviso(Alert.AlertType.ERROR, "Não foi possível salvar os relatórios",
                    e.getMessage() + "\n\nPasta: " + c.configuracao().pasta());
        }
    }

    private RelatorioTxt.Contexto contexto() {
        int id = cfgAtual == null ? 0 : cfgAtual.deviceId();
        return new RelatorioTxt.Contexto(Versao.atual(), id, descricaoFonte, mapa.versao(), ZoneId.systemDefault());
    }

    /** Aviso que não bloqueia a leitura (o ciclo pode terminar no meio de uma atualização da tela). */
    private void aviso(Alert.AlertType tipo, String titulo, String texto) {
        Alert a = new Alert(tipo, texto);
        a.setHeaderText(titulo);
        a.initOwner(cena.getWindow());
        ultimoAviso = a;
        a.show();
    }

    private void mostrarEstado(EstadoConexao e, String detalhe) {
        if (servico == null && e != EstadoConexao.DESCONECTADO) {
            return;
        }
        if (e == EstadoConexao.CONECTADO) {
            detalheConexao = detalhe == null ? "" : detalhe;
        }
        estado.setText(e.rotulo() + (detalhe == null || detalhe.isBlank() ? "" : " · " + detalhe));
        marcarEstado(switch (e) {
            case CONECTADO -> "estado-ok";
            case DESCONECTADO -> "estado-desligado";
            default -> "estado-alerta";
        });
        if (e == EstadoConexao.DESCONECTADO) {
            resumo.setText("");
            ultima.setText("");
        }
    }

    private void marcarEstado(String classe) {
        estado.getStyleClass().removeAll("estado-ok", "estado-alerta", "estado-desligado");
        estado.getStyleClass().add(classe);
    }

    private void habilitarCampos(boolean habilitar) {
        porta.setDisable(!habilitar);
        atualizarPortas.setDisable(!habilitar);
        baud.setDisable(!habilitar);
        deviceId.setDisable(!habilitar);
        quantidade.setDisable(!habilitar);
        configuracao.definirEditavel(habilitar);
    }

    private static void erro(String titulo, String mensagem) {
        Alert a = new Alert(Alert.AlertType.ERROR, mensagem);
        a.setHeaderText(titulo);
        a.showAndWait();
    }

    @Override
    public void stop() {
        if (cicloAtual != null) {
            // Fechar a janela no meio do ciclo não pode perder as leituras.
            RegistroCiclo c = cicloAtual;
            cicloAtual = null;
            c.finalizar(Instant.now(), RegistroCiclo.MotivoFim.CONEXAO_ENCERRADA);
            try {
                GeradorRelatorios.gravar(c, contexto());
            } catch (IOException | RuntimeException e) {
                System.getLogger(JanelaPrincipal.class.getName())
                        .log(System.Logger.Level.ERROR, "Relatórios não gravados ao fechar", e);
            }
        }
        if (servico != null) {
            servico.parar();
        }
    }
}
