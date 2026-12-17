package br.com.wbm.controlar.app;

import br.com.wbm.controlar.comms.FonteModbusRtu;
import br.com.wbm.controlar.comms.FonteSimulada;
import br.com.wbm.controlar.comms.PortasSeriais;
import br.com.wbm.controlar.core.CategoriaErro;
import br.com.wbm.controlar.core.CodigosErro;
import br.com.wbm.controlar.core.ComandoSetpoint;
import br.com.wbm.controlar.core.ConfiguracaoCiclo;
import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.EstadoConexao;
import br.com.wbm.controlar.core.FonteDeDados;
import br.com.wbm.controlar.core.GeradorRelatorios;
import br.com.wbm.controlar.core.InfoValvulaWifi;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.RegistroCiclo;
import br.com.wbm.controlar.core.RelatorioTxt;
import br.com.wbm.controlar.core.ServicoLeitura;
import br.com.wbm.controlar.core.SinalValvula;
import br.com.wbm.controlar.core.Varredura;
import br.com.wbm.controlar.core.VersoesFirmware;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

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
 * Um mestre da janela (Mestre 1, 2 ou 3): conexão, informações, cards, controle, log, ciclo e a barra de estado.
 * Cada sessão tem sua própria leitura; mestres na mesma COM dividem a porta (um pergunta de cada vez).
 */
final class SessaoMestre {
    final int numero;
    private final JanelaPrincipal j;

    final ComboBox<String> porta = new ComboBox<>();
    final ComboBox<Integer> baud = new ComboBox<>();
    final TextField deviceId = new TextField("201");
    final Spinner<Integer> quantidade = new Spinner<>(1, 20, 20);
    final Button conectar = new Button("Conectar");
    final Button ciclo = new Button("Iniciar ciclo");
    private final Label estadoGrande = new Label("Desconectado");
    private final Label pontoConexao = new Label("●");
    private final Label infoId = new Label("-");
    private final Label infoFuncao = new Label("-");
    private final Label infoValvulas = new Label("-");
    private final Label infoResumo = new Label("-");
    private final Label infoUltima = new Label("-");
    private final Label infoFirmware = new Label("-");
    VersoesFirmware versoesAtuais;
    private final Button botaoPaineis = new Button();
    PainelControle controle;
    final LogEventos log = new LogEventos();
    private final Map<Integer, LeituraValvula> anteriores = new HashMap<>();
    private boolean mestreRespondendo = true;
    private int selecionada = 1;
    private final Button atualizarPortas = new Button("↻");
    final Label estado = new Label(EstadoConexao.DESCONECTADO.rotulo());
    private final Label resumo = new Label("");
    private final Label ultima = new Label("");
    private final Label infoCiclo = new Label("");
    private final FlowPane grade = new FlowPane(12, 12);
    final List<CardValvula> cards = new ArrayList<>();
    private final Map<Integer, String> series = new HashMap<>();
    /** Último sinal lido no dashboard do mestre, por número da válvula. */
    private final Map<Integer, SinalValvula> sinais = new HashMap<>();
    final Button atualizarSinal = new Button("📶  Atualizar sinal");
    /** "auto a cada 10 min · próxima 16:40" ao lado do botão. */
    final Label infoSinalAuto = new Label("");
    /** Liga/desliga o sinal automático (o mesmo ajuste da página Configurações). */
    final javafx.scene.control.ToggleButton sinalAuto = new javafx.scene.control.ToggleButton();
    /** Liga/desliga o modo exibição (o mesmo para os 3 mestres). */
    final javafx.scene.control.ToggleButton exibicao = new javafx.scene.control.ToggleButton();
    /** "Mestre 1 · ID 120 · próximo em 7 s", só no modo exibição. */
    final Label tituloExibicao = new Label();
    /** Data e hora no topo do modo exibição. */
    final Label relogioExibicao = new Label();
    /** Setas do modo exibição: página anterior / próxima (zeram os 10 s). */
    final Button voltarExibicao = new Button("◀");
    final Button avancarExibicao = new Button("▶");
    private final Label tituloValvulas = JanelaPrincipal.titulo("Válvulas");
    private HBox topoMestre;
    private HBox paineisBaixo;
    private ScrollPane rolagemCards;
    private final java.util.List<javafx.scene.Node> soForaDaExibicao = new ArrayList<>();
    /** Cards grandes da página atual do modo exibição. */
    private final javafx.scene.layout.GridPane gradeExibicao = new javafx.scene.layout.GridPane();
    private final javafx.scene.layout.StackPane centroExibicao = new javafx.scene.layout.StackPane(gradeExibicao);
    private boolean emExibicao;
    /** Página do modo exibição (um mestre com muitas válvulas pode ter mais de uma) e quantas há. */
    int paginaExibicao;
    int paginasExibicao = 1;
    static final double GAP_EXIBICAO = 22;
    /** Menor card grande que ainda dá para ler de longe; abaixo disso, divide em páginas. */
    static final double TILE_MIN_L = 270, TILE_MIN_A = 250;
    /** Ciclos lidos de cada válvula pelo Wi-Fi, deste mestre (pelo ID). */
    private Map<Integer, InfoValvulaWifi> ciclosLidos = new HashMap<>();
    private int idDosCiclos = -1;
    ServicoLeitura servico;
    /** Versão do firmware do mestre lida na página dele pelo Wi-Fi (com o sinal). */
    String versaoWeb;
    java.time.LocalTime versaoWebEm;
    FonteSimulada simulador;
    private String detalheConexao = "";
    ConfiguracaoSerial cfgAtual;
    private String descricaoFonte = "";
    RegistroCiclo cicloAtual;
    private String ultimoOperador = "";

    /** Conteúdo da página do mestre e a parte dele na barra de estado. */
    final VBox pagina;
    final HBox rodape;

    SessaoMestre(int numero, JanelaPrincipal janela) {
        this.numero = numero;
        this.j = janela;
        baud.getItems().setAll(ConfiguracaoSerial.BAUD_RATES);
        baud.setValue(19200);
        deviceId.setPrefColumnCount(4);
        deviceId.setTextFormatter(new TextFormatter<String>(m -> m.getControlNewText().matches("\\d{0,3}") ? m : null));
        quantidade.setPrefWidth(80);
        quantidade.setEditable(true);
        listarPortas();
        if (Boolean.getBoolean("controlar.simulador") || "simulada".equalsIgnoreCase(System.getProperty("fonte"))) {
            porta.setValue(JanelaPrincipal.SIMULADOR);
        }
        carregarCampos();
        atualizarPortas.setOnAction(e -> listarPortas());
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
        conectar.getStyleClass().add("botao-ok");
        conectar.setMinWidth(150);
        controle = new PainelControle(this::enviarSetpoint, this::selecionar);
        controle.definirQuantidade(quantidade.getValue());

        // --- Conexão com o mestre ---
        Label tituloConexao = JanelaPrincipal.titulo("Conexão com o Mestre " + numero);
        pontoConexao.getStyleClass().addAll("ponto", "ponto-desligado");
        pontoConexao.setStyle("-fx-font-size: 18px;");
        estadoGrande.getStyleClass().addAll("estado-conexao", "texto-desligado");
        HBox linhaEstado = new HBox(8, pontoConexao, estadoGrande);
        linhaEstado.setAlignment(Pos.CENTER_LEFT);
        VBox blocoEstado = new VBox(6, tituloConexao, linhaEstado);
        porta.setPrefWidth(200);
        baud.setPrefWidth(110);
        deviceId.setPrefWidth(70);
        HBox campoPorta = new HBox(4, porta, atualizarPortas);
        HBox campos = new HBox(14,
                campo("Porta COM", campoPorta), campo("Baud Rate", baud),
                campo("Device ID", deviceId), campo("Válvulas", quantidade));
        campos.setAlignment(Pos.BOTTOM_LEFT);
        ciclo.setMinWidth(Region.USE_PREF_SIZE);
        HBox botoes = new HBox(8, conectar, ciclo);
        botoes.setAlignment(Pos.CENTER_RIGHT);
        for (javafx.scene.Node n : campos.getChildren()) {
            ((Region) n).setMinWidth(Region.USE_PREF_SIZE);
        }
        quantidade.setMinWidth(80);
        deviceId.setMinWidth(70);
        Region espacoConexao = new Region();
        HBox.setHgrow(espacoConexao, Priority.ALWAYS);
        HBox linhaCima = new HBox(16, blocoEstado, espacoConexao, botoes);
        linhaCima.setAlignment(Pos.CENTER_LEFT);
        VBox painelConexao = new VBox(12, linhaCima, campos);
        painelConexao.getStyleClass().add("painel");
        HBox.setHgrow(painelConexao, Priority.ALWAYS);

        // --- Informações do mestre ---
        javafx.scene.layout.GridPane info = new javafx.scene.layout.GridPane();
        info.setHgap(12);
        info.setVgap(3);
        int li = 0;
        for (Object[] par : new Object[][]{{"Mestre (ID)", infoId}, {"Função / mapa", infoFuncao},
                {"Válvulas", infoValvulas}, {"Situação", infoResumo}, {"Última leitura", infoUltima},
                {"Firmware", infoFirmware}}) {
            Label nome = new Label((String) par[0]);
            nome.getStyleClass().add("info-nome");
            nome.setMinWidth(Region.USE_PREF_SIZE);
            ((Label) par[1]).getStyleClass().add("info-valor");
            info.addRow(li++, nome, (Label) par[1]);
        }
        VBox painelMestre = new VBox(8, JanelaPrincipal.titulo("Informações do Mestre"), info);
        painelMestre.getStyleClass().add("painel");
        painelMestre.setMinWidth(290);
        painelMestre.setPrefWidth(300);
        HBox topo = new HBox(14, painelConexao, painelMestre);
        topoMestre = topo;

        // --- Válvulas ---
        grade.setPadding(new Insets(2));
        grade.setRowValignment(javafx.geometry.VPos.TOP);
        ScrollPane rolagem = new ScrollPane(grade);
        rolagemCards = rolagem;
        rolagem.viewportBoundsProperty().addListener((o, a, n) -> {
            if (emExibicao) {
                javafx.application.Platform.runLater(this::ajustarExibicao);
            }
        });
        rolagem.setFitToWidth(true);
        rolagem.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        montarCards(quantidade.getValue());
        quantidade.valueProperty().addListener((o, a, n) -> {
            if (servico == null) {
                montarCards(n);
                controle.definirQuantidade(n);
                j.aoMudarQuantidade(this);
            }
        });
        Label legenda = new Label("Clique num card para escolher a válvula no controle");
        legenda.getStyleClass().add("info-nome");
        Region espacoV = new Region();
        HBox.setHgrow(espacoV, Priority.ALWAYS);
        botaoPaineis.getStyleClass().add("botao-tema");
        botaoPaineis.setMinWidth(Region.USE_PREF_SIZE);
        atualizarSinal.getStyleClass().add("botao-tema");
        atualizarSinal.setMinWidth(Region.USE_PREF_SIZE);
        atualizarSinal.setTooltip(new javafx.scene.control.Tooltip(
                "Entra na rede Wi-Fi do mestre, lê o sinal de cada válvula e volta para o Wi-Fi de antes."));
        atualizarSinal.setOnAction(e -> atualizarSinal());
        infoSinalAuto.getStyleClass().add("info-nome");
        infoSinalAuto.managedProperty().bind(infoSinalAuto.visibleProperty());
        infoSinalAuto.setVisible(false);
        sinalAuto.getStyleClass().add("botao-tema");
        sinalAuto.setMinWidth(Region.USE_PREF_SIZE);
        sinalAuto.setTooltip(new javafx.scene.control.Tooltip(
                "Liga ou desliga a leitura automática do sinal. O intervalo fica em Configurações → Wi-Fi do mestre."));
        Runnable textoAuto = () -> sinalAuto.setText(sinalAuto.isSelected() ? "⏱  Auto: ligado" : "⏱  Auto: desligado");
        sinalAuto.selectedProperty().addListener((o, a, n) -> textoAuto.run());
        textoAuto.run();
        exibicao.getStyleClass().add("botao-tema");
        exibicao.setMinWidth(Region.USE_PREF_SIZE);
        exibicao.setTooltip(new javafx.scene.control.Tooltip(
                "Modo exibição: tela cheia só com os cards, trocando de mestre a cada 10 s (só os conectados). Esc sai."));
        Runnable textoExibicao = () -> exibicao.setText(exibicao.isSelected() ? "✕  Sair da exibição" : "📺  Exibição");
        exibicao.selectedProperty().addListener((o, a, n) -> textoExibicao.run());
        textoExibicao.run();
        tituloExibicao.getStyleClass().add("titulo-exibicao");
        tituloExibicao.managedProperty().bind(tituloExibicao.visibleProperty());
        tituloExibicao.setVisible(false);
        tituloValvulas.managedProperty().bind(tituloValvulas.visibleProperty());
        for (javafx.scene.Node n : List.of(legenda, sinalAuto, atualizarSinal, botaoPaineis)) {
            n.managedProperty().bind(n.visibleProperty());
            soForaDaExibicao.add(n);
        }
        soForaDaExibicao.add(tituloValvulas);
        relogioExibicao.getStyleClass().add("relogio-exibicao");
        relogioExibicao.setMinWidth(Region.USE_PREF_SIZE);
        voltarExibicao.getStyleClass().addAll("botao-tema", "seta-exibicao");
        avancarExibicao.getStyleClass().addAll("botao-tema", "seta-exibicao");
        voltarExibicao.setTooltip(new javafx.scene.control.Tooltip("Página anterior (seta ←)"));
        avancarExibicao.setTooltip(new javafx.scene.control.Tooltip("Próxima página (seta →)"));
        voltarExibicao.setFocusTraversable(false);
        avancarExibicao.setFocusTraversable(false);
        voltarExibicao.setOnAction(e -> j.paginaExibicao(-1));
        avancarExibicao.setOnAction(e -> j.paginaExibicao(+1));
        for (javafx.scene.Node n : List.of(relogioExibicao, voltarExibicao, avancarExibicao)) {
            n.managedProperty().bind(n.visibleProperty());
            n.setVisible(false);
        }
        centroExibicao.setAlignment(Pos.CENTER);
        HBox topoValvulas = new HBox(10, tituloValvulas, tituloExibicao, espacoV, legenda, infoSinalAuto,
                voltarExibicao, avancarExibicao, relogioExibicao, exibicao, sinalAuto, atualizarSinal, botaoPaineis);
        topoValvulas.setAlignment(Pos.CENTER_LEFT);
        VBox painelValvulas = new VBox(10, topoValvulas, rolagem);
        painelValvulas.getStyleClass().add("painel");
        VBox.setVgrow(rolagem, Priority.ALWAYS);
        VBox.setVgrow(painelValvulas, Priority.ALWAYS);

        // --- Controle e log ---
        controle.setPrefWidth(340);
        controle.setMinWidth(320);
        HBox.setHgrow(log, Priority.ALWAYS);
        HBox baixo = new HBox(14, controle, log);
        paineisBaixo = baixo;
        baixo.setMinHeight(Region.USE_PREF_SIZE);
        baixo.managedProperty().bind(baixo.visibleProperty());
        botaoPaineis.setOnAction(e -> {
            baixo.setVisible(!baixo.isVisible());
            JanelaPrincipal.salvarPreferencia(JanelaPrincipal.PREF_PAINEIS, !baixo.isVisible());
            atualizarBotaoPaineis(baixo.isVisible());
        });
        baixo.setVisible(!JanelaPrincipal.lerPreferencia(JanelaPrincipal.PREF_PAINEIS));
        atualizarBotaoPaineis(baixo.isVisible());
        log.setPrefHeight(290);

        infoCiclo.setMaxWidth(Double.MAX_VALUE);
        infoCiclo.setVisible(false);
        infoCiclo.managedProperty().bind(infoCiclo.visibleProperty());
        infoCiclo.getStyleClass().add("info-ciclo");
        topo.managedProperty().bind(topo.visibleProperty());
        pagina = new VBox(14, topo, infoCiclo, painelValvulas, baixo);
        pagina.setPadding(new Insets(16));

        estado.getStyleClass().add("estado-desligado");
        Label nomeRodape = new Label("Mestre " + numero + ":");
        nomeRodape.getStyleClass().add("barra-estado-info");
        rodape = new HBox(16, nomeRodape, estado, resumo, ultima);
        rodape.setAlignment(Pos.CENTER_LEFT);
        selecionar(1);
        deviceId.textProperty().addListener((o, a, n) -> {
            j.aoMudarSessao(this);
            mostrarLembretes();
        });
    }

    // --- Preferências deste mestre (porta, baud, ID e válvulas da última conexão) ---

    private java.util.prefs.Preferences prefs() {
        return java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).node("mestre" + numero);
    }

    private void carregarCampos() {
        try {
            var p = prefs();
            String pt = p.get("porta", null);
            if (pt != null && porta.getItems().contains(pt) && !Boolean.getBoolean("controlar.simulador")) {
                porta.setValue(pt);
            }
            int b = p.getInt("baud", 19200);
            if (ConfiguracaoSerial.BAUD_RATES.contains(b)) {
                baud.setValue(b);
            }
            deviceId.setText(p.get("id", numero == 1 ? "201" : ""));
            quantidade.getValueFactory().setValue(Math.max(1, Math.min(20, p.getInt("valvulas", 20))));
        } catch (RuntimeException e) {
            // sem preferências: valores padrão
        }
    }

    private void salvarCampos(ConfiguracaoSerial cfg) {
        try {
            var p = prefs();
            p.put("porta", cfg.porta());
            p.putInt("baud", cfg.baudRate());
            p.put("id", String.valueOf(cfg.deviceId()));
            p.putInt("valvulas", quantidade.getValue());
        } catch (RuntimeException e) {
            // vale só nesta sessão
        }
    }

    /** ID do mestre: o conectado, ou o digitado. */
    int idAtual() {
        if (servico != null && cfgAtual != null) {
            return cfgAtual.deviceId();
        }
        return Integer.parseInt(deviceId.getText().strip());
    }

    boolean conectado() {
        return servico != null;
    }

    /** Nome curto para o menu: "Mestre 1 · ID 120". */
    String rotulo() {
        String id = servico != null && cfgAtual != null ? String.valueOf(cfgAtual.deviceId()) : deviceId.getText().strip();
        return "Mestre " + numero + (id.isEmpty() ? "" : " · ID " + id);
    }

    /** "ok", "alerta", "erro" ou "desligado", para o ponto do menu. */
    String tipoEstado() {
        if (servico == null) {
            return "desligado";
        }
        if (servico.estado() != EstadoConexao.CONECTADO) {
            return "alerta";
        }
        return mestreRespondendo ? "ok" : "erro";
    }

    // --- Lembretes do operador em cada card, guardados por ID do mestre e válvula ---

    private static java.util.prefs.Preferences prefsLembretes() {
        return java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).node("lembretes");
    }

    /** "m120v3"; sem ID digitado, usa a posição do mestre no app ("s1v3"). */
    private String chaveLembrete(int no) {
        String id = servico != null && cfgAtual != null ? String.valueOf(cfgAtual.deviceId()) : deviceId.getText().strip();
        return (id.isEmpty() ? "s" + numero : "m" + id) + "v" + no;
    }

    /** Põe em cada card o lembrete salvo para o mestre atual. */
    private void mostrarLembretes() {
        for (CardValvula c : cards) {
            String chave = chaveLembrete(c.no());
            String salvo;
            try {
                salvo = prefsLembretes().get(chave, "");
            } catch (RuntimeException e) {
                salvo = "";
            }
            c.definirLembrete(salvo, t -> salvarLembrete(chave, t));
        }
    }

    private static void salvarLembrete(String chave, String texto) {
        try {
            if (texto.isEmpty()) {
                prefsLembretes().remove(chave);
            } else {
                prefsLembretes().put(chave, texto);
            }
        } catch (RuntimeException e) {
            // Sem onde salvar: vale só nesta sessão.
        }
    }

    // --- Ciclos (contagem lida da própria válvula pelo Wi-Fi), guardados por ID do mestre ---

    private static java.util.prefs.Preferences prefsCiclos() {
        return java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).node("ciclos");
    }

    private void carregarCiclos(int id) {
        if (id == idDosCiclos) {
            return;
        }
        idDosCiclos = id;
        ciclosLidos = new HashMap<>();
        try {
            var p = prefsCiclos();
            for (int no = 1; no <= 30; no++) {
                int este = no;
                InfoValvulaWifi.carregar(no, p.get("m" + id + "v" + no, null)).ifPresent(i -> ciclosLidos.put(este, i));
            }
        } catch (RuntimeException e) {
            // sem onde ler: começa vazio
        }
    }

    /** Guarda os ciclos lidos de uma válvula deste mestre e mostra no card. */
    void registrarCiclos(InfoValvulaWifi info) {
        int id;
        try {
            id = idAtual();
        } catch (NumberFormatException e) {
            id = 0;
        }
        carregarCiclos(id);
        ciclosLidos.put(info.valvula(), info);
        try {
            prefsCiclos().put("m" + id + "v" + info.valvula(), info.gravar());
        } catch (RuntimeException e) {
            // vale só nesta sessão
        }
        cards.stream().filter(c -> c.no() == info.valvula()).forEach(c -> c.mostrarCiclos(info));
    }

    /** A válvula responde neste mestre (para conferir a volta depois de atualizar o firmware). */
    boolean valvulaOnline(int no) {
        LeituraValvula l = anteriores.get(no);
        return l != null && !l.naoCadastrada() && CodigosErro.classificar(l.erro()) != CategoriaErro.SEM_COMUNICACAO;
    }

    // --- Sinal pelo Wi-Fi do mestre ---

    /** Lê o sinal das válvulas no mestre, pelo Wi-Fi dele, e mostra nos cards. */
    void atualizarSinal() {
        atualizarSinal(false, () -> { });
    }

    /**
     * Lê o sinal. No modo automático não abre janela de erro (só log) e, com o Wi-Fi ocupado, desiste em silêncio.
     * {@code aoTerminar} roda na thread da tela quando acaba (com ou sem sucesso).
     */
    void atualizarSinal(boolean automatico, Runnable aoTerminar) {
        String senha = j.configuracao.senhaMestre.getText();
        int id;
        try {
            id = idAtual();
        } catch (NumberFormatException e) {
            if (!automatico) {
                JanelaPrincipal.erro("Device ID inválido", "Preencha o Device ID do Mestre " + numero + ".");
            }
            aoTerminar.run();
            return;
        }
        if (!j.reservarWifi(automatico)) {
            aoTerminar.run();
            return;
        }
        var leitor = j.novoAtualizador();
        atualizarSinal.setDisable(true);
        String textoBotao = "📶  Atualizar sinal";
        log.registrar(null, automatico ? "Lendo sinal (automático)" : "Lendo sinal no Wi-Fi do mestre", "ID " + id, LogEventos.Tipo.INFO);
        var ouvinte = new br.com.wbm.controlar.comms.AtualizadorValvula.Ouvinte() {
            @Override
            public void etapa(String t) {
                Platform.runLater(() -> atualizarSinal.setText("📶  " + (t.length() > 40 ? t.substring(0, 39) + "…" : t)));
            }

            @Override
            public void progresso(double f) {
            }
        };
        Thread.ofVirtual().start(() -> {
            List<SinalValvula> lidos = null;
            java.util.Optional<String> versaoLida = java.util.Optional.empty();
            String falha = null;
            try {
                var leitura = leitor.lerMestre(id, senha, ouvinte);
                lidos = leitura.sinais();
                versaoLida = leitura.versao();
            } catch (IOException ex) {
                falha = ex.getMessage();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                falha = "Interrompido.";
            } finally {
                j.liberarWifi();
            }
            var fl = lidos;
            var fv = versaoLida;
            String ff = falha;
            Platform.runLater(() -> {
                atualizarSinal.setText(textoBotao);
                fv.ifPresent(v -> {
                    if (!v.equals(versaoWeb)) {
                        log.registrar(null, "Versão do mestre (pelo Wi-Fi)", v, LogEventos.Tipo.INFO);
                    }
                    versaoWeb = v;
                    versaoWebEm = java.time.LocalTime.now();
                    atualizarInfoFirmware();
                    j.aoLerFirmware(this);
                });
                atualizarSinal.setDisable(false);
                if (fl == null) {
                    log.registrar(null, "Falha ao ler o sinal: " + ff, null, LogEventos.Tipo.ERRO);
                    if (!automatico) {
                        JanelaPrincipal.erro("Não consegui ler o sinal do Mestre " + numero, ff);
                    }
                    aoTerminar.run();
                    return;
                }
                sinais.clear();
                fl.forEach(sv -> sinais.put(sv.id(), sv));
                cards.forEach(c -> c.mostrarSinal(sinais.get(c.no())));
                long ruins = fl.stream().filter(sv -> sv.nivel() == SinalValvula.Nivel.RUIM).count();
                log.registrar(null, "Sinal lido no mestre", fl.size() + " válvulas" + (ruins > 0 ? ", " + ruins + " com sinal ruim" : ""),
                        ruins > 0 ? LogEventos.Tipo.ALERTA : LogEventos.Tipo.OK);
                for (var sv : fl) {
                    if (sv.nivel() == SinalValvula.Nivel.RUIM) {
                        log.registrar(sv.id(), "Sinal ruim", sv.resumo(), LogEventos.Tipo.ALERTA);
                    }
                }
                aoTerminar.run();
            });
        });
    }

    // --- Modo exibição: só os cards, ampliados para caber na tela ---

    void definirExibicao(boolean ligar) {
        if (ligar == emExibicao) {
            return;
        }
        emExibicao = ligar;
        topoMestre.setVisible(!ligar);
        soForaDaExibicao.forEach(n -> n.setVisible(!ligar));
        tituloExibicao.setVisible(ligar);
        relogioExibicao.setVisible(ligar);
        voltarExibicao.setVisible(ligar);
        avancarExibicao.setVisible(ligar);
        paineisBaixo.setVisible(!ligar && !JanelaPrincipal.lerPreferencia(JanelaPrincipal.PREF_PAINEIS));
        if (ligar) {
            paginaExibicao = 0;
            rolagemCards.setContent(centroExibicao);
            rolagemCards.setFitToHeight(true);
            rolagemCards.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            javafx.application.Platform.runLater(this::ajustarExibicao);
        } else {
            gradeExibicao.getChildren().clear();
            rolagemCards.setContent(grade);
            rolagemCards.setFitToHeight(false);
            rolagemCards.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        }
    }

    /** Vai para uma página do modo exibição (0 = primeira). */
    void mostrarPaginaExibicao(int p) {
        paginaExibicao = p;
        ajustarExibicao();
    }

    /**
     * Monta a página atual com cards grandes: o maior tamanho que cabe, sem ficar menor que
     * {@link #TILE_MIN_L} x {@link #TILE_MIN_A}; se não couberem todos, divide em páginas iguais.
     */
    void ajustarExibicao() {
        if (!emExibicao || cards.isEmpty()) {
            return;
        }
        var vp = rolagemCards.getViewportBounds();
        double larg = vp.getWidth() - 4;
        double alt = vp.getHeight() - 4;
        if (larg <= 0 || alt <= 0) {
            return;
        }
        double gap = GAP_EXIBICAO;
        int n = cards.size();
        int maxCol = Math.max(1, (int) ((larg + gap) / (TILE_MIN_L + gap)));
        int maxLin = Math.max(1, (int) ((alt + gap) / (TILE_MIN_A + gap)));
        paginasExibicao = (n + maxCol * maxLin - 1) / (maxCol * maxLin);
        int porPagina = (n + paginasExibicao - 1) / paginasExibicao;
        int colunas = maxCol;
        double melhor = -1;
        for (int col = 1; col <= Math.min(maxCol, porPagina); col++) {
            int lin = (porPagina + col - 1) / col;
            if (lin > maxLin) {
                continue;
            }
            double w = (larg - (col - 1) * gap) / col;
            double h = (alt - (lin - 1) * gap) / lin;
            double z = Math.min(w / TILE_MIN_L, h / TILE_MIN_A);
            if (z > melhor) {
                melhor = z;
                colunas = col;
            }
        }
        int linhas = (porPagina + colunas - 1) / colunas;
        double w = Math.min((larg - (colunas - 1) * gap) / colunas, 620);
        double h = Math.min((alt - (linhas - 1) * gap) / linhas, 520);
        // O card grande tem uns 15 em de largura e 12,5 em de altura de conteúdo (mais as margens).
        double fonte = Math.max(13, Math.min(34, Math.min((w - 36) / 15.2, (h - 28) / 12.5)));
        if (paginaExibicao >= paginasExibicao) {
            paginaExibicao = 0;
        }
        int ini = paginaExibicao * porPagina;
        int fim = Math.min(n, ini + porPagina);
        gradeExibicao.setHgap(gap);
        gradeExibicao.setVgap(gap);
        gradeExibicao.setAlignment(Pos.CENTER);
        gradeExibicao.getChildren().clear();
        for (int i = ini; i < fim; i++) {
            CardValvula c = cards.get(i);
            c.ajustarTile(w, h, fonte);
            gradeExibicao.add(c.tileExibicao(), (i - ini) % colunas, (i - ini) / colunas);
        }
    }

    private void atualizarBotaoPaineis(boolean visiveis) {
        botaoPaineis.setText(visiveis ? "▾  Ocultar controle e log" : "▴  Mostrar controle e log");
    }

    private static VBox campo(String rotulo, javafx.scene.Node controle) {
        Label l = new Label(rotulo);
        l.getStyleClass().add("rotulo-campo");
        return new VBox(4, l, controle);
    }

    /** Escolhe a válvula do painel de controle e destaca o card dela. */
    void selecionar(int no) {
        selecionada = no;
        for (CardValvula c : cards) {
            c.marcarSelecionado(c.no() == no);
        }
        if (controle.valvula.getValue() == null || controle.valvula.getValue() != no) {
            controle.selecionar(no);
        }
        atualizarStatusControle();
    }

    private void atualizarStatusControle() {
        CardValvula c = cards.stream().filter(x -> x.no() == selecionada).findFirst().orElse(null);
        if (c == null || servico == null) {
            controle.mostrarStatus(servico == null ? "Desconectado" : "", "desligado");
            return;
        }
        String t = c.textoStatus();
        controle.mostrarStatus(t, switch (t) {
            case "Online" -> "ok";
            case "Offline" -> "erro";
            case "Sem resposta" -> "alerta";
            default -> "desligado";
        });
    }

    void listarPortas() {
        String atual = porta.getValue();
        porta.getItems().setAll(JanelaPrincipal.SIMULADOR);
        PortasSeriais.listar().forEach(p -> porta.getItems().add(p.nome()));
        porta.setValue(atual != null && porta.getItems().contains(atual)
                ? atual
                : porta.getItems().size() > 1 ? porta.getItems().get(1) : JanelaPrincipal.SIMULADOR);
    }

    private void montarCards(int n) {
        cards.clear();
        for (int no = 1; no <= n; no++) {
            int este = no;
            CardValvula card = new CardValvula(no, series.get(no), s -> series.put(este, s), c -> selecionar(c.no()));
            card.mostrarCiclos(servico != null ? ciclosLidos.get(no) : null);
            card.mostrarSinal(sinais.get(no));
            cards.add(card);
        }
        grade.getChildren().setAll(cards);
        mostrarLembretes();
        cards.forEach(c -> c.mostrarFirmware(versoesAtuais));
        resumo.setText("");
        anteriores.clear();
        if (controle != null) {
            cards.forEach(c -> c.marcarSelecionado(c.no() == selecionada));
        }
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
            // Sinal e ID lidos no Wi-Fi do mestre também zeram: só valem enquanto conectado a ele.
            sinais.clear();
            cards.forEach(c -> c.mostrarSinal(null));
            // Ciclos ficam guardados, mas só aparecem enquanto conectado.
            cards.forEach(c -> c.mostrarCiclos(null));
            anteriores.clear();
            versoesAtuais = null;
            versaoWeb = null;
            versaoWebEm = null;
            infoFirmware.setText("-");
            habilitarCampos(true);
            conectar.setText("Conectar");
            conectar.getStyleClass().setAll("button", "botao-ok");
            controle.definirHabilitado(false);
            atualizarStatusControle();
            log.registrar(null, "Desconectado do mestre", null, LogEventos.Tipo.INFO);
            j.aoMudarSessao(this);
            return;
        }
        ConfiguracaoSerial cfg;
        try {
            String id = deviceId.getText().strip();
            if (id.isEmpty()) {
                throw new IllegalArgumentException("Digite o Device ID do Mestre " + numero + " (1 a 247).");
            }
            if (porta.getValue() == null) {
                throw new IllegalArgumentException("Escolha uma porta.");
            }
            cfg = j.configuracao.montar(porta.getValue(), baud.getValue(), Integer.parseInt(id));
            j.conferirConflito(this, cfg);
        } catch (IllegalArgumentException e) {
            JanelaPrincipal.erro("Configuração inválida", e.getMessage());
            return;
        }
        cfgAtual = cfg;
        salvarCampos(cfg);
        FonteDeDados fonte;
        if (JanelaPrincipal.SIMULADOR.equals(cfg.porta())) {
            simulador = new FonteSimulada();
            simulador.definirChanceTimeout(j.configuracao.chanceFalhas());
            simulador.definirMestreDesligado(j.configuracao.mestreDesligado.isSelected());
            fonte = simulador;
        } else {
            fonte = new FonteModbusRtu(cfg, j.mapa);
        }
        descricaoFonte = JanelaPrincipal.SIMULADOR.equals(cfg.porta()) ? JanelaPrincipal.SIMULADOR + ", ID " + cfg.deviceId() : cfg.descricao();
        carregarCiclos(cfg.deviceId());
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

                    @Override
                    public void aoLerFirmware(VersoesFirmware versoes) {
                        Platform.runLater(() -> mostrarFirmware(versoes));
                    }
                });
        habilitarCampos(false);
        controle.definirQuantidade(quantidade.getValue());
        controle.definirHabilitado(true);
        mestreRespondendo = true;
        infoId.setText(String.valueOf(cfg.deviceId()));
        infoFuncao.setText("FC" + cfg.funcao().rotulo() + " · " + j.mapa.versao());
        infoValvulas.setText(String.valueOf(quantidade.getValue()));
        log.registrar(null, "Conectando em " + cfg.porta(), "ID " + cfg.deviceId(), LogEventos.Tipo.INFO);
        String vizinhos = j.sessoes.stream()
                .filter(o -> o != this && o.conectado() && o.cfgAtual != null && !JanelaPrincipal.SIMULADOR.equals(cfg.porta())
                        && o.cfgAtual.porta().equalsIgnoreCase(cfg.porta()))
                .map(o -> "Mestre " + o.numero + " (ID " + o.cfgAtual.deviceId() + ")")
                .collect(java.util.stream.Collectors.joining(", "));
        if (!vizinhos.isEmpty()) {
            log.registrar(null, cfg.porta() + " dividida com " + vizinhos,
                    "mesmo conversor RS-485, um mestre pergunta por vez", LogEventos.Tipo.INFO);
        }
        conectar.setText("Desconectar");
        cards.forEach(c -> c.mostrarCiclos(ciclosLidos.get(c.no())));
        conectar.getStyleClass().setAll("button", "botao-perigo");
        ciclo.setDisable(false);
        servico.iniciar();
        j.aoMudarSessao(this);
    }

    /** Confirma com o operador e manda o setpoint pela thread de leitura. */
    private void enviarSetpoint(int no, String digitado) {
        ServicoLeitura s = servico;
        CardValvula card = cards.stream().filter(c -> c.no() == no).findFirst().orElse(null);
        if (s == null || card == null) {
            return;
        }
        int valor;
        try {
            valor = Integer.parseInt(digitado.strip());
            ComandoSetpoint.validar(card.no(), valor);
        } catch (IllegalArgumentException e) {
            JanelaPrincipal.erro("Setpoint inválido", e instanceof NumberFormatException
                    ? "Digite o setpoint: 1 a 100, 150 (standby), 199 (reset de erros) ou 250 (reset do erro 6)."
                    : e.getMessage());
            return;
        }
        String texto = "Mestre " + numero + ", válvula " + card.no() + ": enviar setpoint " + ComandoSetpoint.descrever(valor)
                + "?\n\nO mestre ID " + cfgAtual.deviceId() + " recebe o valor no registrador "
                + ComandoSetpoint.registrador(card.no()) + " e manda para a válvula pelo LoRa.";
        if (card.categoriaAtual() == CategoriaErro.SIMULACAO) {
            texto += "\n\nAtenção: o mestre está em SIMULAÇÃO e ignora setpoint vindo do Modbus.";
        }
        ButtonType enviarBt = new ButtonType("Enviar", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelarBt = new ButtonType("Cancelar", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirma = new Alert(Alert.AlertType.CONFIRMATION, texto, enviarBt, cancelarBt);
        confirma.setHeaderText("Confirmar envio de setpoint");
        confirma.initOwner(j.cena.getWindow());
        Tema.aplicar(confirma);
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
            if (causa == null) {
                log.registrar(card.no(), "Setpoint enviado", ComandoSetpoint.descrever(valor), LogEventos.Tipo.OK);
            } else {
                log.registrar(card.no(), "Falha ao enviar setpoint: " + detalhe, ComandoSetpoint.descrever(valor), LogEventos.Tipo.ERRO);
            }
            if (cicloNoEnvio != null) {
                cicloNoEnvio.registrarComando(new RegistroCiclo.Comando(agora, card.no(), valor, causa == null, detalhe));
            }
        }));
    }

    private void mostrar(Varredura v) {
        if (servico == null) {
            return; // leitura que chegou depois de desconectar
        }
        boolean respondiaAntes = mestreRespondendo;
        cards.forEach(c -> c.atualizar(v));
        registrarMudancas(v);
        atualizarStatusControle();
        infoUltima.setText(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
                .format(v.horario()) + (v.sucesso() ? " · " + v.tempoRespostaMs() + " ms" : " · sem resposta"));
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
            mostrarEstadoGrande(v.sucesso() ? "Conectado" : "Mestre não responde", v.sucesso() ? "ok" : "alerta");
        }
        if (respondiaAntes != mestreRespondendo) {
            j.aoMudarSessao(this);
        }
        if (!v.sucesso()) {
            resumo.setText("");
            ultima.setText(CardValvula.textoFalha(v.resultado()));
            ultima.getStyleClass().setAll("label", "estado-alerta");
            return;
        }
        long ok = cards.stream().filter(c -> c.categoriaAtual() == CategoriaErro.OK).count();
        long semCom = cards.stream().filter(c -> c.categoriaAtual() == CategoriaErro.SEM_COMUNICACAO).count();
        long naoCadastradas = cards.stream().filter(CardValvula::naoCadastrada).count();
        long comErro = cards.size() - ok - semCom - naoCadastradas;
        String extra = naoCadastradas == 0 ? "" : " · " + naoCadastradas + " não cadastrada" + (naoCadastradas == 1 ? "" : "s");
        resumo.setText(ok + " ok · " + comErro + " erro/aviso · " + semCom + " sem comunicação" + extra);
        infoResumo.setText(ok + " ok · " + comErro + " erro · " + semCom + " offline" + extra);
        ultima.setText("Última leitura " + v.tempoRespostaMs() + " ms");
        ultima.getStyleClass().setAll("label");
    }

    /** Versões de firmware lidas do mestre: cards, painel do mestre, log e ciclo. */
    void mostrarFirmware(VersoesFirmware v) {
        if (servico == null) {
            return; // chegou depois de desconectar
        }
        VersoesFirmware antes = versoesAtuais;
        versoesAtuais = v;
        cards.forEach(c -> c.mostrarFirmware(v));
        j.aoLerFirmware(this);
        if (cicloAtual != null) {
            cicloAtual.registrarFirmware(v);
        }
        int n = cards.size();
        if (!v.suportado()) {
            infoFirmware.setText("mestre sem suporte");
            atualizarInfoFirmware();
            if (antes == null) {
                log.registrar(null, "O firmware do mestre não informa as versões", "30300–30370", LogEventos.Tipo.INFO);
            }
            return;
        }
        int antigas = v.contar(VersoesFirmware.Status.DESATUALIZADA, n);
        infoFirmware.setText("mestre " + v.versaoMestreTexto() + (antigas > 0 ? " · " + antigas + " válvula(s) desatualizada(s)" : ""));
        atualizarInfoFirmware();
        if (antes == null || !antes.suportado()) {
            log.registrar(null, "Versões de firmware lidas", "mestre " + v.versaoMestreTexto() + " · "
                    + antigas + " desatualizada(s)", antigas > 0 ? LogEventos.Tipo.ALERTA : LogEventos.Tipo.OK);
            return;
        }
        for (VersoesFirmware.Valvula val : v.valvulas()) {
            if (val.no() > n) {
                continue;
            }
            long buildAntes = antes.valvula(val.no()).map(VersoesFirmware.Valvula::build).orElse(0L);
            if (val.conhecido() && val.build() != buildAntes) {
                log.registrar(val.no(), "Nova versão de firmware", val.versaoTexto(),
                        v.status(val) == VersoesFirmware.Status.DESATUALIZADA ? LogEventos.Tipo.ALERTA : LogEventos.Tipo.OK);
            }
        }
    }

    /** Quando o Modbus não informa a versão do mestre, mostra a lida pelo Wi-Fi. */
    private void atualizarInfoFirmware() {
        if (versaoWeb == null || servico == null) {
            return;
        }
        VersoesFirmware v = versoesAtuais;
        if (v == null || !v.suportado() || v.versaoMestre() <= 0) {
            String hora = versaoWebEm == null ? "" : " · " + versaoWebEm.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            infoFirmware.setText(versaoWeb + hora);
            infoFirmware.setTooltip(new javafx.scene.control.Tooltip("Lida na página do mestre pelo Wi-Fi (botão Atualizar sinal)."));
        }
    }

    /** Põe no log o que mudou desde a varredura anterior: resposta do mestre, erro, setpoint e posição. */
    private void registrarMudancas(Varredura v) {
        if (!v.sucesso()) {
            if (mestreRespondendo) {
                log.registrar(null, "Falha de comunicação: " + CardValvula.textoFalha(v.resultado()), "-", LogEventos.Tipo.ERRO);
            }
            mestreRespondendo = false;
            return;
        }
        if (!mestreRespondendo) {
            log.registrar(null, "Mestre voltou a responder", v.tempoRespostaMs() + " ms", LogEventos.Tipo.OK);
        }
        mestreRespondendo = true;
        for (LeituraValvula l : v.leituras()) {
            LeituraValvula a = anteriores.put(l.no(), l);
            if (a == null) {
                continue; // primeira leitura: não é mudança
            }
            if (a.erro() != l.erro()) {
                LogEventos.Tipo tipo = switch (CardValvula.classe(l.erro())) {
                    case "card-ok", "card-sim-ok" -> LogEventos.Tipo.OK;
                    case "card-manual" -> LogEventos.Tipo.ALERTA;
                    default -> LogEventos.Tipo.ERRO;
                };
                log.registrar(l.no(), l.erro() == 0 ? "Sem erro" : CodigosErro.descrever(l.erro()), "código " + l.erro(), tipo);
            }
            if (a.setpoint() != l.setpoint()) {
                log.registrar(l.no(), "Setpoint (retorno)", l.emStandby() ? "standby" : l.setpoint() + " %", LogEventos.Tipo.INFO);
            }
            if (a.posicao() != l.posicao()) {
                log.registrar(l.no(), "Posição atual", l.posicao() + " %", LogEventos.Tipo.OK);
            }
        }
    }

    private void abrirDialogoCiclo() {
        DialogoCiclo d = new DialogoCiclo(j.cena.getWindow(), cards.size(), series, ultimoOperador, j.ultimaPasta);
        Tema.aplicar(d);
        d.showAndWait().ifPresent(this::iniciarCiclo);
    }

    /** Começa a gravar as leituras para os relatórios. */
    void iniciarCiclo(ConfiguracaoCiclo c) {
        if (servico == null || cicloAtual != null) {
            return;
        }
        ultimoOperador = c.operador();
        j.ultimaPasta = c.pasta();
        cicloAtual = new RegistroCiclo(c, Instant.now());
        if (versoesAtuais != null) {
            cicloAtual.registrarFirmware(versoesAtuais);
        }
        for (CardValvula card : cards) {
            var ns = c.series().get(card.no());
            series.put(card.no(), ns == null ? "" : ns.valor());
            card.definirSerie(ns == null ? "" : ns.valor());
            card.definirSerieEditavel(false);
            card.marcarNoCiclo(ns != null);
        }
        ciclo.setText("Encerrar ciclo");
        infoCiclo.setVisible(true);
        log.registrar(null, "Ciclo iniciado por " + c.operador(), c.series().size() + " válvula(s)", LogEventos.Tipo.INFO);
        mostrarCiclo(cicloAtual.inicio());
    }

    private void mostrarCiclo(Instant agora) {
        RegistroCiclo c = cicloAtual;
        String total = c.configuracao().duracao().map(SessaoMestre::relogio).orElse("sem limite");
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
        log.registrar(null, "Ciclo encerrado: " + motivo.texto(), null, LogEventos.Tipo.INFO);
        infoCiclo.setText("");
        infoCiclo.setVisible(false);
        try {
            List<Path> arquivos = GeradorRelatorios.gravar(c, contexto());
            StringBuilder lista = new StringBuilder();
            arquivos.forEach(a -> lista.append(a.getFileName()).append('\n'));
            j.aviso(Alert.AlertType.INFORMATION, "Mestre " + numero + " · ciclo encerrado: " + motivo.texto(),
                    arquivos.size() + " relatório(s) salvo(s) em\n" + c.configuracao().pasta() + "\n\n" + lista);
        } catch (IOException | RuntimeException e) {
            j.aviso(Alert.AlertType.ERROR, "Não foi possível salvar os relatórios do Mestre " + numero,
                    e.getMessage() + "\n\nPasta: " + c.configuracao().pasta());
        }
    }

    private RelatorioTxt.Contexto contexto() {
        int id = cfgAtual == null ? 0 : cfgAtual.deviceId();
        return new RelatorioTxt.Contexto(Versao.atual(), id, descricaoFonte, j.mapa.versao(), ZoneId.systemDefault());
    }

    private void mostrarEstado(EstadoConexao e, String detalhe) {
        if (servico == null && e != EstadoConexao.DESCONECTADO) {
            return;
        }
        if (e == EstadoConexao.CONECTADO) {
            detalheConexao = detalhe == null ? "" : detalhe;
        }
        estado.setText(e.rotulo() + (detalhe == null || detalhe.isBlank() ? "" : " · " + detalhe));
        mostrarEstadoGrande(e.rotulo(), switch (e) {
            case CONECTADO -> "ok";
            case DESCONECTADO -> "desligado";
            default -> "alerta";
        });
        if (e == EstadoConexao.RECONECTANDO) {
            log.registrar(null, "Reconectando: " + (detalhe == null ? "" : detalhe), null, LogEventos.Tipo.ALERTA);
        } else if (e == EstadoConexao.CONECTADO) {
            log.registrar(null, "Conectado ao mestre", null, LogEventos.Tipo.OK);
        }
        marcarEstado(switch (e) {
            case CONECTADO -> "estado-ok";
            case DESCONECTADO -> "estado-desligado";
            default -> "estado-alerta";
        });
        if (e == EstadoConexao.DESCONECTADO) {
            resumo.setText("");
            ultima.setText("");
            for (Label l : List.of(infoId, infoFuncao, infoValvulas, infoResumo, infoUltima, infoFirmware)) {
                l.setText("-");
            }
        }
        j.aoMudarSessao(this);
    }

    private void mostrarEstadoGrande(String texto, String tipo) {
        estadoGrande.setText(texto);
        estadoGrande.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta", "texto-desligado");
        estadoGrande.getStyleClass().add("texto-" + tipo);
        pontoConexao.getStyleClass().removeAll("ponto-ok", "ponto-erro", "ponto-alerta", "ponto-desligado");
        pontoConexao.getStyleClass().add("ponto-" + tipo);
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
    }

    /** Ao fechar a janela: grava o ciclo em andamento e para a leitura. */
    void fechar() {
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
