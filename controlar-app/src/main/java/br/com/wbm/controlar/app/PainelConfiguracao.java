package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.Paridade;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Callback;

import java.util.function.DoubleConsumer;
import java.util.function.Function;

/**
 * Tela "Configuração avançada" (ERS RF06, RF07). Os campos seriais ficam travados
 * enquanto há conexão; os controles do simulador valem na hora.
 */
final class PainelConfiguracao extends ScrollPane {
    private static final ConfiguracaoSerial PADRAO = ConfiguracaoSerial.padrao("-");

    final ComboBox<Paridade> paridade = new ComboBox<>();
    final ComboBox<Integer> dataBits = new ComboBox<>();
    final ComboBox<Integer> stopBits = new ComboBox<>();
    final Spinner<Integer> timeout = new Spinner<>(50, 10_000, PADRAO.timeoutMs(), 50);
    final Spinner<Integer> tentativas = new Spinner<>(1, 10, PADRAO.tentativas());
    final Spinner<Integer> intervalo = new Spinner<>(100, 60_000, PADRAO.intervaloMs(), 100);
    final ComboBox<FuncaoLeitura> funcao = new ComboBox<>();
    /** Senha da rede Wi-Fi ControlAr_M&lt;ID&gt; do mestre (a mesma usada para abrir o dashboard pelo celular). */
    final javafx.scene.control.PasswordField senhaMestre = new javafx.scene.control.PasswordField();
    /** Atualizar o sinal sozinho a cada N minutos (todos os mestres conectados, um por vez). */
    final CheckBox sinalAuto = new CheckBox("Atualizar o sinal sozinho a cada");
    final Spinner<Integer> sinalAutoMin = new Spinner<>(1, 240, 10);
    /** Senha padrão da rede do mestre, informada pelo operador (a mesma do modo setup da válvula). */
    static final String SENHA_MESTRE_PADRAO = PainelAtualizacaoFirmware.SENHA_PADRAO;
    final CheckBox mestreDesligado = new CheckBox("Simular mestre desligado (todas as leituras dão timeout)");
    final Slider falhas = new Slider(0, 50, 3);
    private final Button restaurar = new Button("Restaurar padrão");
    private final Label aviso = new Label();

    PainelConfiguracao(MapaRegistradores mapa, DoubleConsumer aoMudarFalhas, java.util.function.Consumer<Boolean> aoMudarDesligado) {
        paridade.getItems().setAll(Paridade.values());
        paridade.setCellFactory(celula(PainelConfiguracao::nomeParidade));
        paridade.setButtonCell(celula(PainelConfiguracao::nomeParidade).call(null));
        dataBits.getItems().setAll(7, 8);
        stopBits.getItems().setAll(1, 2);
        funcao.getItems().setAll(FuncaoLeitura.values());
        funcao.setCellFactory(celula(PainelConfiguracao::nomeFuncao));
        funcao.setButtonCell(celula(PainelConfiguracao::nomeFuncao).call(null));
        for (Spinner<Integer> s : java.util.List.of(timeout, tentativas, intervalo)) {
            s.setEditable(true);
            s.setPrefWidth(110);
        }
        paridade.setPrefWidth(260);
        funcao.setPrefWidth(260);
        restaurar.setOnAction(e -> restaurarPadrao());
        restaurarPadrao();

        GridPane serial = grade();
        int l = 0;
        serial.addRow(l++, rotulo("Paridade"), paridade);
        serial.addRow(l++, rotulo("Data bits"), dataBits);
        serial.addRow(l++, rotulo("Stop bits"), stopBits);
        serial.addRow(l++, rotulo("Timeout (ms)"), timeout, dica("Tempo máximo esperando o mestre responder."));
        serial.addRow(l++, rotulo("Tentativas"), tentativas, dica("Quantas vezes repetir um pedido sem resposta."));
        serial.addRow(l++, rotulo("Intervalo (ms)"), intervalo, dica("Pausa entre uma varredura e a próxima."));
        serial.addRow(l, rotulo("Função de leitura"), funcao,
                dica("Padrão 04: confirmado no mestre real. A 03 devolve os setpoints (4xxxx)."));

        falhas.setShowTickLabels(true);
        falhas.setShowTickMarks(true);
        falhas.setMajorTickUnit(10);
        falhas.setPrefWidth(260);
        Label valorFalhas = new Label();
        valorFalhas.textProperty().bind(falhas.valueProperty().asString("%.0f %%"));
        falhas.valueProperty().addListener((o, a, n) -> aoMudarFalhas.accept(n.doubleValue() / 100.0));
        mestreDesligado.selectedProperty().addListener((o, a, n) -> aoMudarDesligado.accept(n));
        GridPane simulador = grade();
        simulador.addRow(0, rotulo("Falhas de comunicação"), new HBox(8, falhas, valorFalhas));
        simulador.add(mestreDesligado, 0, 1, 3, 1);

        GridPane infoMapa = grade();
        infoMapa.addRow(0, rotulo("Versão"), new Label(mapa.versao()));
        infoMapa.addRow(1, rotulo("Erro"), new Label(faixa(mapa.baseErro(), mapa)));
        infoMapa.addRow(2, rotulo("Posição"), new Label(faixa(mapa.basePosicao(), mapa)));
        infoMapa.addRow(3, rotulo("Temperatura"), new Label(faixa(mapa.baseTemperatura(), mapa)));
        infoMapa.addRow(4, rotulo("Setpoint"), new Label(faixa(mapa.baseSetpoint(), mapa)));

        aviso.getStyleClass().add("config-aviso");
        aviso.setWrapText(true);
        HBox botoes = new HBox(12, restaurar, aviso);
        botoes.setAlignment(Pos.CENTER_LEFT);

        GridPane wifiMestre = grade();
        senhaMestre.setText(lerSenhaMestre());
        senhaMestre.setPrefColumnCount(16);
        senhaMestre.setPromptText("senha da rede do mestre");
        senhaMestre.textProperty().addListener((o, a, n) -> salvarSenhaMestre(n));
        wifiMestre.addRow(0, rotulo("Senha da rede"), senhaMestre);
        sinalAuto.setSelected(lerPref("sinalAuto", false));
        sinalAutoMin.getValueFactory().setValue(Math.max(1, Math.min(240, lerPrefInt("sinalAutoMin", 10))));
        sinalAutoMin.setEditable(true);
        sinalAutoMin.setPrefWidth(90);
        sinalAuto.selectedProperty().addListener((o, a, n) -> salvarPref("sinalAuto", n));
        sinalAutoMin.valueProperty().addListener((o, a, n) -> { if (n != null) salvarPrefInt("sinalAutoMin", n); });
        HBox linhaAuto = new HBox(8, sinalAuto, sinalAutoMin, new Label("minutos"));
        linhaAuto.setAlignment(Pos.CENTER_LEFT);
        wifiMestre.add(linhaAuto, 0, 1, 2, 1);

        VBox conteudo = new VBox(14,
                titulo("Comunicação serial"), serial, botoes,
                titulo("Wi-Fi do mestre (sinal das válvulas)"),
                dica("O botão \"Atualizar sinal\" entra na rede ControlAr_M<ID> do mestre e lê o dashboard dele. "
                        + "Já vem com a senha padrão; só mude se o mestre usar outra. Ela fica salva neste PC."),
                wifiMestre,
                dica("No modo automático o app lê todos os mestres conectados, um de cada vez. Durante cada leitura "
                        + "(uns 20 a 40 s por mestre) o PC sai do Wi-Fi atual e depois volta sozinho. Falhas vão só para o log, "
                        + "sem janela de erro."),
                titulo("Simulador"), dica("Só vale quando a porta é \"Simulador\". Muda na hora, sem desconectar."), simulador,
                titulo("Mapa de registradores"), dica("Para trocar, edite registradores.properties (veja o README)."), infoMapa);
        conteudo.setPadding(new Insets(20));
        conteudo.setMaxWidth(760);
        setContent(conteudo);
        setFitToWidth(true);
    }

    private static java.util.prefs.Preferences prefs() {
        return java.util.prefs.Preferences.userNodeForPackage(PainelConfiguracao.class);
    }

    private static boolean lerPref(String k, boolean padrao) {
        try {
            return prefs().getBoolean(k, padrao);
        } catch (RuntimeException e) {
            return padrao;
        }
    }

    private static int lerPrefInt(String k, int padrao) {
        try {
            return prefs().getInt(k, padrao);
        } catch (RuntimeException e) {
            return padrao;
        }
    }

    private static void salvarPref(String k, boolean v) {
        try {
            prefs().putBoolean(k, v);
        } catch (RuntimeException e) {
            // vale só nesta sessão
        }
    }

    private static void salvarPrefInt(String k, int v) {
        try {
            prefs().putInt(k, v);
        } catch (RuntimeException e) {
            // vale só nesta sessão
        }
    }

    private static String lerSenhaMestre() {
        try {
            String s = java.util.prefs.Preferences.userNodeForPackage(PainelConfiguracao.class)
                    .get("senhaWifiMestre", SENHA_MESTRE_PADRAO);
            return s.isBlank() ? SENHA_MESTRE_PADRAO : s;
        } catch (RuntimeException e) {
            return SENHA_MESTRE_PADRAO;
        }
    }

    private static void salvarSenhaMestre(String senha) {
        try {
            java.util.prefs.Preferences.userNodeForPackage(PainelConfiguracao.class).put("senhaWifiMestre", senha);
        } catch (RuntimeException e) {
            // vale só nesta sessão
        }
    }

    /** Trava os campos seriais enquanto conectado: mudar a porta aberta não teria efeito. */
    void definirEditavel(boolean editavel) {
        for (var c : java.util.List.of(paridade, dataBits, stopBits, timeout, tentativas, intervalo, funcao, restaurar)) {
            c.setDisable(!editavel);
        }
        aviso.setText(editavel ? "" : "Desconecte para mudar a comunicação serial.");
    }

    /** Monta a configuração completa a partir da barra de conexão e desta tela. */
    ConfiguracaoSerial montar(String porta, int baudRate, int deviceId) {
        return new ConfiguracaoSerial(porta, baudRate, dataBits.getValue(), paridade.getValue(), stopBits.getValue(),
                deviceId, valor(timeout), valor(tentativas), valor(intervalo), funcao.getValue());
    }

    double chanceFalhas() {
        return falhas.getValue() / 100.0;
    }

    void restaurarPadrao() {
        paridade.setValue(PADRAO.paridade());
        dataBits.setValue(PADRAO.dataBits());
        stopBits.setValue(PADRAO.stopBits());
        timeout.getValueFactory().setValue(PADRAO.timeoutMs());
        tentativas.getValueFactory().setValue(PADRAO.tentativas());
        intervalo.getValueFactory().setValue(PADRAO.intervaloMs());
        funcao.setValue(PADRAO.funcao());
    }

    /** Lê o texto digitado no spinner mesmo que o operador não tenha apertado Enter. */
    private static int valor(Spinner<Integer> s) {
        String t = s.getEditor().getText().strip();
        try {
            int v = Integer.parseInt(t);
            s.getValueFactory().setValue(v);
        } catch (NumberFormatException e) {
            s.getEditor().setText(String.valueOf(s.getValue()));
        }
        return s.getValue();
    }

    private static String faixa(int base, MapaRegistradores mapa) {
        return base + " a " + (base + mapa.valvulasMaximo() - 1);
    }

    static String nomeParidade(Paridade p) {
        return switch (p) {
            case NENHUMA -> "Nenhuma (N)";
            case PAR -> "Par (E)";
            case IMPAR -> "Ímpar (O)";
        };
    }

    static String nomeFuncao(FuncaoLeitura f) {
        return switch (f) {
            case FC03 -> "03 - Read Holding Registers";
            case FC04 -> "04 - Read Input Registers";
        };
    }

    private static <T> Callback<javafx.scene.control.ListView<T>, ListCell<T>> celula(Function<T, String> texto) {
        return lv -> new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean vazio) {
                super.updateItem(item, vazio);
                setText(vazio || item == null ? null : texto.apply(item));
            }
        };
    }

    private static GridPane grade() {
        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(8);
        return g;
    }

    private static Label titulo(String t) {
        Label l = new Label(t);
        l.getStyleClass().add("config-titulo");
        return l;
    }

    private static Label rotulo(String t) {
        Label l = new Label(t);
        l.setMinWidth(150);
        return l;
    }

    private static Label dica(String t) {
        Label l = new Label(t);
        l.getStyleClass().add("config-dica");
        l.setWrapText(true);
        return l;
    }
}
