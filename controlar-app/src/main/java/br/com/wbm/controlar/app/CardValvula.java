package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.CategoriaErro;
import br.com.wbm.controlar.core.CodigosErro;
import br.com.wbm.controlar.core.ComandoSetpoint;
import br.com.wbm.controlar.core.IdadeDado;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.NumeroSerie;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.Varredura;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.Instant;
import java.util.function.Consumer;

/**
 * Card de uma válvula na Home (ERS RF09 a RF11, RF13). Só deve ser mexido na thread do JavaFX.
 * Numa falha do mestre, os últimos valores ficam visíveis, esmaecidos, com o motivo da falha.
 */
final class CardValvula extends VBox {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final String[] ESTADOS = {"card-ok", "card-erro", "card-semcom", "card-simulacao",
            "card-manual", "card-semresposta", "card-aguardando", "card-sim-ok", "card-sim-erro"};

    private final int no;
    private final TextField serie = new TextField();
    private final Label setpoint = valor();
    private final Label posicao = valor();
    private final Label temperatura = valor();
    private final Label estado = new Label("Aguardando leitura");
    private final Label rodape = new Label("");
    private final Label idade = new Label("");
    private IdadeDado idadeDado = new IdadeDado();
    private final TextField novoSetpoint = new TextField();
    private final Button enviar = new Button("Enviar");
    private final Label comando = new Label("");
    private CategoriaErro ultimaCategoria;

    /** Quem envia o setpoint de fato (a janela, que confirma com o operador e fala com o serviço). */
    interface EnvioSetpoint {
        void enviar(CardValvula card, String valorDigitado);
    }

    CardValvula(int no, String serieInicial, Consumer<String> aoMudarSerie) {
        this(no, serieInicial, aoMudarSerie, null);
    }

    CardValvula(int no, String serieInicial, Consumer<String> aoMudarSerie, EnvioSetpoint envio) {
        this.no = no;
        getStyleClass().addAll("card", "card-aguardando");
        setPadding(new Insets(10));
        setSpacing(6);
        setPrefWidth(200);

        Label titulo = new Label("Válvula " + no);
        titulo.getStyleClass().add("card-titulo");
        Label ns = new Label("NS");
        ns.getStyleClass().add("card-rotulo");
        serie.setPromptText("0000");
        serie.setPrefColumnCount(4);
        serie.setMaxWidth(64);
        serie.getStyleClass().add("card-serie");
        serie.setTextFormatter(new TextFormatter<String>(m -> NumeroSerie.parcialValido(m.getControlNewText()) ? m : null));
        serie.setText(serieInicial == null ? "" : serieInicial);
        serie.textProperty().addListener((o, a, n) -> {
            marcarSerieIncompleta();
            aoMudarSerie.accept(n);
        });
        marcarSerieIncompleta();
        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        HBox topo = new HBox(6, titulo, espaco, ns, serie);
        topo.setAlignment(Pos.CENTER_LEFT);

        estado.getStyleClass().add("card-estado");
        estado.setWrapText(true);
        estado.setPrefWidth(176);
        estado.setMinHeight(Region.USE_PREF_SIZE);
        rodape.getStyleClass().add("card-rodape");
        idade.getStyleClass().add("card-idade");

        GridPane grade = new GridPane();
        grade.setHgap(12);
        grade.setVgap(2);
        grade.addRow(0, rotulo("Setpoint"), setpoint);
        grade.addRow(1, rotulo("Posição"), posicao);
        grade.addRow(2, rotulo("Temperatura"), temperatura);
        novoSetpoint.setPromptText("SP");
        novoSetpoint.setPrefColumnCount(3);
        novoSetpoint.setMaxWidth(52);
        novoSetpoint.getStyleClass().add("card-serie");
        novoSetpoint.setTextFormatter(new TextFormatter<String>(m -> m.getControlNewText().matches("\\d{0,3}") ? m : null));
        enviar.getStyleClass().add("botao-enviar");
        Runnable acao = () -> {
            if (envio != null && !enviar.isDisabled()) {
                envio.enviar(this, novoSetpoint.getText());
            }
        };
        enviar.setOnAction(e -> acao.run());
        novoSetpoint.setOnAction(e -> acao.run());
        Label rotuloSp = rotulo("Novo SP");
        enviar.setMinWidth(Region.USE_PREF_SIZE);
        rotuloSp.setMinWidth(Region.USE_PREF_SIZE);
        HBox linhaComando = new HBox(6, rotuloSp, novoSetpoint, enviar);
        linhaComando.setAlignment(Pos.CENTER_LEFT);
        comando.getStyleClass().add("card-comando");
        comando.setWrapText(true);
        comando.setPrefWidth(176);
        comando.setMinHeight(Region.USE_PREF_SIZE);
        comando.setManaged(false);
        comando.setVisible(false);
        definirComandoHabilitado(false);
        if (envio == null) {
            linhaComando.setManaged(false);
            linhaComando.setVisible(false);
        }
        getChildren().addAll(topo, grade, estado, idade, rodape, linhaComando, comando);
    }

    /** Trava o nº de série durante o ciclo: ele já está no relatório. */
    void definirSerieEditavel(boolean editavel) {
        serie.setEditable(editavel);
    }

    void definirSerie(String valor) {
        serie.setText(valor == null ? "" : valor);
    }

    /** O envio de setpoint só fica liberado com o mestre conectado. */
    void definirComandoHabilitado(boolean habilitado) {
        novoSetpoint.setDisable(!habilitado);
        enviar.setDisable(!habilitado);
    }

    /** Mostra no card o resultado do último setpoint enviado. */
    void mostrarComando(int valor, Instant quando, boolean sucesso, String detalhe) {
        comando.getStyleClass().removeAll("comando-ok", "comando-falha", "comando-enviando");
        String hora = HORA.format(quando);
        if (sucesso) {
            comando.setText("Setpoint " + ComandoSetpoint.descrever(valor) + " enviado às " + hora);
            comando.getStyleClass().add("comando-ok");
            novoSetpoint.clear();
        } else {
            comando.setText("Falha ao enviar " + ComandoSetpoint.descrever(valor) + " às " + hora + ": " + detalhe);
            comando.getStyleClass().add("comando-falha");
        }
        comando.setManaged(true);
        comando.setVisible(true);
    }

    void mostrarEnviando(int valor) {
        comando.getStyleClass().removeAll("comando-ok", "comando-falha", "comando-enviando");
        comando.getStyleClass().add("comando-enviando");
        comando.setText("Enviando " + ComandoSetpoint.descrever(valor) + "…");
        comando.setManaged(true);
        comando.setVisible(true);
    }

    /** Destaca as válvulas que estão no ciclo em andamento. */
    void marcarNoCiclo(boolean noCiclo) {
        getStyleClass().remove("card-no-ciclo");
        if (noCiclo) {
            getStyleClass().add("card-no-ciclo");
        }
    }

    /** Volta o card ao estado inicial (ao desconectar do mestre). O nº de série fica. */
    void limpar() {
        setpoint.setText("--");
        posicao.setText("--");
        temperatura.setText("--");
        estado.setText("Aguardando leitura");
        rodape.setText("");
        idade.setText("");
        idadeDado = new IdadeDado();
        ultimaCategoria = null;
        comando.setText("");
        comando.setManaged(false);
        comando.setVisible(false);
        definirComandoHabilitado(false);
        marcar("card-aguardando");
    }

    int no() {
        return no;
    }

    /** Categoria da última leitura boa; nula antes da primeira leitura ou em falha do mestre. */
    CategoriaErro categoriaAtual() {
        return ultimaCategoria;
    }

    void atualizar(Varredura v) {
        rodape.setText(HORA.format(v.horario()) + " · " + (v.sucesso() ? v.tempoRespostaMs() + " ms" : v.resultado().rotulo()));
        if (!v.sucesso()) {
            idade.setText(idadeDado.texto(v.horario()));
            ultimaCategoria = null;
            marcar("card-semresposta");
            estado.setText(textoFalha(v.resultado()));
            return;
        }
        LeituraValvula l = v.valvula(no).orElse(null);
        if (l == null) {
            return;
        }
        idadeDado.registrar(l, v.horario());
        idade.setText(idadeDado.texto(v.horario()));
        setpoint.setText(l.emStandby() ? "standby" : l.setpoint() + " %");
        posicao.setText(l.posicao() + " %");
        temperatura.setText(l.temperatura() + " °C");
        estado.setText(l.erro() + " · " + CodigosErro.descrever(l.erro()));
        ultimaCategoria = l.categoriaErro();
        marcar(classe(l.erro()));
    }

    static String textoFalha(ResultadoLeitura r) {
        return switch (r) {
            case TIMEOUT -> "Sem resposta do mestre (timeout)";
            case ERRO_CRC -> "Resposta do mestre corrompida (CRC)";
            case EXCECAO_MODBUS -> "Mestre recusou o pedido (exceção Modbus)";
            case RESPOSTA_INVALIDA -> "Resposta inesperada do mestre";
            case PORTA_INDISPONIVEL -> "Porta serial desconectada";
            case OK -> "";
        };
    }

    private void marcarSerieIncompleta() {
        boolean incompleta = !serie.getText().isEmpty() && NumeroSerie.ler(serie.getText()).isEmpty();
        serie.getStyleClass().remove("serie-incompleta");
        if (incompleta) {
            serie.getStyleClass().add("serie-incompleta");
        }
    }

    /** Verde sem erro, vermelho com problema. Em simulação (20 a 27) a cor segue o erro de base, com borda azul. */
    static String classe(int erro) {
        return switch (CodigosErro.classificar(erro)) {
            case OK -> "card-ok";
            // Pedido do operador: vermelho para qualquer problema da válvula, inclusive sem comunicação (7).
            case ERRO_VALVULA, DESCONHECIDO, SEM_COMUNICACAO -> "card-erro";
            case SIMULACAO -> erro == 20 ? "card-sim-ok" : "card-sim-erro";
            case MANUAL_LOCAL -> "card-manual";
        };
    }

    private void marcar(String classeEstado) {
        getStyleClass().removeAll(ESTADOS);
        getStyleClass().add(classeEstado);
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
