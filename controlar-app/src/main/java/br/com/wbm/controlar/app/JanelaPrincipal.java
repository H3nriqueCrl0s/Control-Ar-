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
import br.com.wbm.controlar.core.CodigosErro;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.MapaRegistradores;
import br.com.wbm.controlar.core.ServicoLeitura;
import br.com.wbm.controlar.core.Varredura;
import br.com.wbm.controlar.core.VersoesFirmware;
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
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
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
 * Janela do ControlAR Monitor: menu lateral (Visão Geral, Configurações), conexão, cards, controle da
 * válvula, log de eventos e barra de estado. Tema claro ou escuro ({@link Tema}).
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
    final TabPane abas = new TabPane(); // mantido para compatibilidade; a navegação agora é pelo menu lateral
    final ToggleGroup menu = new ToggleGroup();
    final StackPane paginas = new StackPane();
    private final Label estadoGrande = new Label("Desconectado");
    private final Label pontoConexao = new Label("●");
    private final Label infoId = new Label("-");
    private final Label infoFuncao = new Label("-");
    private final Label infoValvulas = new Label("-");
    private final Label infoResumo = new Label("-");
    private final Label infoUltima = new Label("-");
    private final Label infoFirmware = new Label("-");
    final PainelFirmware painelFirmware = new PainelFirmware();
    VersoesFirmware versoesAtuais;
    private final Button botaoTema = new Button();
    private final Button recolher = new Button("«");
    private final Button botaoPaineis = new Button();
    private boolean menuRecolhido;
    PainelControle controle;
    final LogEventos log = new LogEventos();
    private final Map<Integer, LeituraValvula> anteriores = new HashMap<>();
    private boolean mestreRespondendo = true;
    private int selecionada = 1;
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
    PainelAtualizacaoFirmware firmware;
    /** Último sinal lido no dashboard do mestre, por número da válvula. */
    private final Map<Integer, br.com.wbm.controlar.core.SinalValvula> sinais = new HashMap<>();
    final Button atualizarSinal = new Button("📶  Atualizar sinal");
    final Button enviarSetupTodas = new Button("Enviar modo setup a todas");
    final Button retirarSetupTodas = new Button("Retirar modo setup");
    final Label estadoSetupTodas = new Label("O mestre precisa estar em modo setup (rede CONTROLADOR_<ID>).");
    /** Ciclos lidos de cada válvula pelo Wi-Fi; guardados entre aberturas do app. */
    private final Map<Integer, br.com.wbm.controlar.core.InfoValvulaWifi> ciclosLidos = carregarCiclos();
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
        Label tituloConexao = titulo("Conexão com o Mestre");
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
        conectar.setMinWidth(150);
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
        VBox painelMestre = new VBox(8, titulo("Informações do Mestre"), info);
        painelMestre.getStyleClass().add("painel");
        painelMestre.setMinWidth(290);
        painelMestre.setPrefWidth(300);
        HBox topo = new HBox(14, painelConexao, painelMestre);

        // --- Válvulas ---
        grade.setPadding(new Insets(2));
        grade.setRowValignment(javafx.geometry.VPos.TOP);
        ScrollPane rolagem = new ScrollPane(grade);
        rolagem.setFitToWidth(true);
        rolagem.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        montarCards(quantidade.getValue());
        quantidade.valueProperty().addListener((o, a, n) -> {
            if (servico == null) {
                montarCards(n);
                controle.definirQuantidade(n);
                if (firmware != null) {
                    firmware.definirQuantidade(n);
                }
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
                "Entra na rede Wi-Fi ControlAr_M<ID> do mestre, lê o sinal de cada válvula no dashboard e volta para o Wi-Fi de antes."));
        atualizarSinal.setOnAction(e -> atualizarSinal());
        HBox topoValvulas = new HBox(10, titulo("Válvulas"), espacoV, legenda, atualizarSinal, botaoPaineis);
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
        baixo.setMinHeight(Region.USE_PREF_SIZE);
        baixo.managedProperty().bind(baixo.visibleProperty());
        botaoPaineis.setOnAction(e -> {
            baixo.setVisible(!baixo.isVisible());
            salvarPreferencia(PREF_PAINEIS, !baixo.isVisible());
            atualizarBotaoPaineis(baixo.isVisible());
        });
        baixo.setVisible(!lerPreferencia(PREF_PAINEIS));
        atualizarBotaoPaineis(baixo.isVisible());
        log.setPrefHeight(290);

        infoCiclo.setMaxWidth(Double.MAX_VALUE);
        infoCiclo.setVisible(false);
        infoCiclo.managedProperty().bind(infoCiclo.visibleProperty());
        infoCiclo.getStyleClass().add("info-ciclo");
        VBox visaoGeral = new VBox(14, topo, infoCiclo, painelValvulas, baixo);
        visaoGeral.setPadding(new Insets(16));

        VBox paginaConfig = new VBox(10, titulo("Configurações"), configuracao);
        paginaConfig.getStyleClass().add("painel");
        VBox.setVgrow(configuracao, Priority.ALWAYS);
        StackPane envoltoConfig = new StackPane(paginaConfig);
        envoltoConfig.setPadding(new Insets(16));
        VBox paginaFw = new VBox(10, titulo("Versões de firmware"), painelFirmware);
        paginaFw.getStyleClass().add("painel");
        paginaFw.setPrefHeight(470);
        paginaFw.setMinHeight(Region.USE_PREF_SIZE);
        VBox.setVgrow(painelFirmware, Priority.ALWAYS);
        firmware = new PainelAtualizacaoFirmware(() -> cena.getWindow(), log, () -> ultimaPasta,
                () -> servico != null,
                no -> {
                    LeituraValvula l = anteriores.get(no);
                    return l != null && br.com.wbm.controlar.core.CodigosErro.classificar(l.erro())
                            != br.com.wbm.controlar.core.CategoriaErro.SEM_COMUNICACAO;
                },
                Boolean.getBoolean("controlar.firmware.simulado"), this::registrarCiclos);
        firmware.definirQuantidade(quantidade.getValue());
        enviarSetupTodas.getStyleClass().add("botao-acento");
        retirarSetupTodas.getStyleClass().add("botao-tema");
        enviarSetupTodas.setOnAction(e -> comandarSetupTodas(true));
        retirarSetupTodas.setOnAction(e -> comandarSetupTodas(false));
        estadoSetupTodas.setWrapText(true);
        estadoSetupTodas.getStyleClass().add("rotulo-campo");
        Label explicaSetup = new Label("Usa o botão ENVIAR MODO SETUP da página do mestre: ele manda todas as válvulas "
                + "cadastradas para modo setup, e cada uma abre a rede VALVULA_<n> para atualizar o firmware ou ler os ciclos. "
                + "O app entra no Wi-Fi do mestre, envia e volta para a rede de antes.");
        explicaSetup.setWrapText(true);
        explicaSetup.getStyleClass().add("config-dica");
        VBox paginaSetup = new VBox(10, titulo("Modo setup das válvulas (pelo mestre)"), explicaSetup,
                new HBox(10, enviarSetupTodas, retirarSetupTodas), estadoSetupTodas);
        paginaSetup.getStyleClass().add("painel");
        VBox conteudoFw = new VBox(14, paginaFw, paginaSetup, firmware);
        conteudoFw.setPadding(new Insets(16));
        javafx.scene.control.ScrollPane envoltoFw = new javafx.scene.control.ScrollPane(conteudoFw);
        envoltoFw.setFitToWidth(true);
        paginas.getChildren().setAll(visaoGeral, envoltoFw, envoltoConfig);

        // --- Menu lateral ---
        Label icone = new Label("◎");
        icone.getStyleClass().add("logo-icone");
        Label nome = new Label("ControlAR");
        nome.getStyleClass().add("logo-nome");
        Label sub = new Label("MONITOR");
        sub.getStyleClass().add("logo-sub");
        nome.setMinWidth(Region.USE_PREF_SIZE);
        HBox logo = new HBox(8, icone, new VBox(-2, nome, sub));
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.setPadding(new Insets(4, 4, 18, 4));
        ToggleButton itemGeral = itemMenu("⌂", "Visão Geral", visaoGeral);
        ToggleButton itemFw = itemMenu("⬆", "Firmware", envoltoFw);
        ToggleButton itemConfig = itemMenu("⚙", "Configurações", envoltoConfig);
        itemGeral.setSelected(true);
        mostrarPagina(visaoGeral);
        menu.selectedToggleProperty().addListener((o, a, n) -> {
            if (n == null) {
                a.setSelected(true); // sempre uma página escolhida
            }
        });
        atualizarBotaoTema();
        botaoTema.getStyleClass().add("botao-tema");
        botaoTema.setMaxWidth(Double.MAX_VALUE);
        botaoTema.setOnAction(e -> {
            Tema.trocar(Tema.atual().outro());
            atualizarBotaoTema();
        });
        Label versao = new Label("Versão " + Versao.atual() + "\nMapa " + mapa.versao());
        versao.getStyleClass().add("versao");
        Region espacoMenu = new Region();
        VBox.setVgrow(espacoMenu, Priority.ALWAYS);
        recolher.getStyleClass().add("botao-recolher");
        recolher.setTooltip(new javafx.scene.control.Tooltip("Ocultar ou mostrar o menu"));
        Region espacoLogo = new Region();
        HBox.setHgrow(espacoLogo, Priority.ALWAYS);
        logo.getChildren().addAll(espacoLogo, recolher);
        VBox lateral = new VBox(6, logo, itemGeral, itemFw, itemConfig, espacoMenu, botaoTema, versao);
        lateral.getStyleClass().add("lateral");
        lateral.setPadding(new Insets(18, 12, 14, 12));
        Runnable aplicarMenu = () -> {
            boolean r = menuRecolhido;
            lateral.setPrefWidth(r ? 64 : 240);
            lateral.setMinWidth(r ? 64 : 240);
            lateral.setMaxWidth(r ? 64 : 240);
            lateral.setPadding(r ? new Insets(18, 8, 14, 8) : new Insets(18, 12, 14, 12));
            for (javafx.scene.Node n : List.of(icone, nome, sub, espacoLogo, versao)) {
                n.setVisible(!r);
                n.setManaged(!r);
            }
            ((javafx.scene.Node) logo.getChildren().get(1)).setVisible(!r);
            ((javafx.scene.Node) logo.getChildren().get(1)).setManaged(!r);
            for (ToggleButton b : List.of(itemGeral, itemFw, itemConfig)) {
                String[] t = (String[]) b.getUserData();
                b.setText(r ? t[0] : t[0] + "   " + t[1]);
                b.setTooltip(r ? new javafx.scene.control.Tooltip(t[1]) : null);
            }
            recolher.setText(r ? "»" : "«");
            atualizarBotaoTema();
        };
        recolher.setOnAction(e -> {
            menuRecolhido = !menuRecolhido;
            salvarPreferencia(PREF_MENU, menuRecolhido);
            aplicarMenu.run();
        });
        menuRecolhido = lerPreferencia(PREF_MENU);
        aplicarMenu.run();

        // --- Barra de estado ---
        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        Label infoMapa = new Label("Mapa " + mapa.versao() + " · v" + Versao.atual());
        infoMapa.getStyleClass().add("barra-estado-info");
        estado.getStyleClass().add("estado-desligado");
        HBox rodape = new HBox(16, estado, resumo, ultima, espaco, infoMapa);
        rodape.setAlignment(Pos.CENTER_LEFT);
        rodape.setPadding(new Insets(6, 12, 6, 12));
        rodape.getStyleClass().add("barra-estado");

        BorderPane raiz = new BorderPane(paginas, null, null, rodape, lateral);
        cena = new Scene(raiz, 1480, 940);
        Tema.aplicar(cena);
        palco.setTitle("ControlAR Monitor " + Versao.atual());
        palco.setScene(cena);
        palco.setMinWidth(1100);
        palco.setMinHeight(700);
        palco.show();
        selecionar(1);
        if (Boolean.getBoolean("controlar.autoconectar")) {
            Platform.runLater(this::alternarConexao); // demonstração: conecta ao abrir
        }
    }

    private ToggleButton itemMenu(String icone, String texto, javafx.scene.Node pagina) {
        ToggleButton b = new ToggleButton(icone + "   " + texto);
        b.setUserData(new String[]{icone, texto});
        b.getStyleClass().add("menu-item");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setToggleGroup(menu);
        b.setOnAction(e -> mostrarPagina(pagina));
        return b;
    }

    private void mostrarPagina(javafx.scene.Node pagina) {
        paginas.getChildren().forEach(n -> n.setVisible(n == pagina));
    }

    private static final String PREF_MENU = "menuRecolhido";
    private static final String PREF_PAINEIS = "paineisOcultos";

    private static Map<Integer, br.com.wbm.controlar.core.InfoValvulaWifi> carregarCiclos() {
        Map<Integer, br.com.wbm.controlar.core.InfoValvulaWifi> m = new HashMap<>();
        try {
            java.util.prefs.Preferences p = java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).node("ciclos");
            for (int no = 1; no <= 30; no++) {
                int este = no;
                br.com.wbm.controlar.core.InfoValvulaWifi.carregar(no, p.get("v" + no, null)).ifPresent(i -> m.put(este, i));
            }
        } catch (RuntimeException e) {
            // sem onde ler: começa vazio
        }
        return m;
    }

    /** Lê o sinal das válvulas no dashboard do mestre, pelo Wi-Fi dele, e mostra nos cards. */
    void atualizarSinal() {
        String senha = configuracao.senhaMestre.getText();
        boolean simulado = Boolean.getBoolean("controlar.firmware.simulado")
                || !System.getProperty("os.name", "").toLowerCase().contains("win");
        if (senha.isBlank() && !simulado) {
            erro("Falta a senha do Wi-Fi do mestre",
                    "Digite em Configurações → Wi-Fi do mestre a senha da rede ControlAr_M<ID> (a mesma do dashboard).");
            return;
        }
        int id;
        try {
            id = servico != null && cfgAtual != null ? cfgAtual.deviceId() : Integer.parseInt(deviceId.getText().strip());
        } catch (NumberFormatException e) {
            erro("Device ID inválido", "Preencha o Device ID do mestre.");
            return;
        }
        br.com.wbm.controlar.comms.RedeWifi wifi = simulado ? new br.com.wbm.controlar.comms.RedeWifiSimulada()
                : br.com.wbm.controlar.comms.RedeWifi.doSistema();
        var leitor = new br.com.wbm.controlar.comms.AtualizadorValvula(wifi,
                simulado ? br.com.wbm.controlar.comms.AtualizadorValvula.envioSimulado()
                        : br.com.wbm.controlar.comms.AtualizadorValvula.ENVIO_REAL,
                java.time.Duration.ofSeconds(25));
        atualizarSinal.setDisable(true);
        String textoBotao = atualizarSinal.getText();
        log.registrar(null, "Lendo sinal no Wi-Fi do mestre", "ControlAr_M" + id, LogEventos.Tipo.INFO);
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
            List<br.com.wbm.controlar.core.SinalValvula> lidos = null;
            String falha = null;
            try {
                lidos = leitor.lerSinal(id, senha, ouvinte);
            } catch (java.io.IOException ex) {
                falha = ex.getMessage();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                falha = "Interrompido.";
            }
            var fl = lidos;
            String ff = falha;
            Platform.runLater(() -> {
                atualizarSinal.setText(textoBotao);
                atualizarSinal.setDisable(false);
                if (fl == null) {
                    log.registrar(null, "Falha ao ler o sinal: " + ff, null, LogEventos.Tipo.ERRO);
                    erro("Não consegui ler o sinal", ff);
                    return;
                }
                sinais.clear();
                fl.forEach(sv -> sinais.put(sv.id(), sv));
                cards.forEach(c -> c.mostrarSinal(sinais.get(c.no())));
                long ruins = fl.stream().filter(sv -> sv.nivel() == br.com.wbm.controlar.core.SinalValvula.Nivel.RUIM).count();
                log.registrar(null, "Sinal lido no dashboard do mestre", fl.size() + " válvulas" + (ruins > 0 ? ", " + ruins + " com sinal ruim" : ""),
                        ruins > 0 ? LogEventos.Tipo.ALERTA : LogEventos.Tipo.OK);
                for (var sv : fl) {
                    if (sv.nivel() == br.com.wbm.controlar.core.SinalValvula.Nivel.RUIM) {
                        log.registrar(sv.id(), "Sinal ruim", sv.resumo(), LogEventos.Tipo.ALERTA);
                    }
                }
            });
        });
    }

    /** Pelo Wi-Fi do mestre em modo setup, manda (ou retira) todas as válvulas cadastradas para modo setup. */
    void comandarSetupTodas(boolean ativar) {
        String senha = configuracao.senhaMestre.getText();
        boolean simulado = Boolean.getBoolean("controlar.firmware.simulado")
                || !System.getProperty("os.name", "").toLowerCase().contains("win");
        int id;
        try {
            id = servico != null && cfgAtual != null ? cfgAtual.deviceId() : Integer.parseInt(deviceId.getText().strip());
        } catch (NumberFormatException e) {
            erro("Device ID inválido", "Preencha o Device ID do mestre.");
            return;
        }
        String texto = ativar
                ? "Mandar TODAS as válvulas cadastradas no mestre " + id + " para modo setup?\n\n"
                  + "Elas param de operar normalmente e abrem a rede VALVULA_<n> até você retirar o modo setup.\n"
                  + "O app vai entrar na rede CONTROLADOR_" + id + " por alguns segundos e depois voltar."
                : "Retirar o modo setup de todas as válvulas do mestre " + id + "?\n\n"
                  + "Elas voltam para o setpoint de antes.";
        ButtonType enviarBt = new ButtonType(ativar ? "Enviar modo setup" : "Retirar", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelarBt = new ButtonType("Cancelar", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirma = new Alert(Alert.AlertType.CONFIRMATION, texto, enviarBt, cancelarBt);
        confirma.setHeaderText(ativar ? "Confirmar modo setup de todas as válvulas" : "Confirmar retirada do modo setup");
        confirma.initOwner(cena.getWindow());
        Tema.aplicar(confirma);
        if (confirma.showAndWait().orElse(cancelarBt) != enviarBt) {
            return;
        }
        br.com.wbm.controlar.comms.RedeWifi wifi = simulado ? new br.com.wbm.controlar.comms.RedeWifiSimulada()
                : br.com.wbm.controlar.comms.RedeWifi.doSistema();
        var cmd = new br.com.wbm.controlar.comms.AtualizadorValvula(wifi,
                simulado ? br.com.wbm.controlar.comms.AtualizadorValvula.envioSimulado()
                        : br.com.wbm.controlar.comms.AtualizadorValvula.ENVIO_REAL,
                java.time.Duration.ofSeconds(25));
        enviarSetupTodas.setDisable(true);
        retirarSetupTodas.setDisable(true);
        String acao = ativar ? "Modo setup enviado a todas as válvulas" : "Modo setup retirado das válvulas";
        log.registrar(null, ativar ? "Enviando modo setup às válvulas" : "Retirando modo setup das válvulas",
                "CONTROLADOR_" + id, LogEventos.Tipo.INFO);
        var ouvinte = new br.com.wbm.controlar.comms.AtualizadorValvula.Ouvinte() {
            @Override
            public void etapa(String t) {
                Platform.runLater(() -> estadoSetupTodas.setText(t));
            }

            @Override
            public void progresso(double f) {
            }
        };
        Thread.ofVirtual().start(() -> {
            java.util.Optional<Boolean> estado = null;
            String falha = null;
            try {
                estado = cmd.comandarSetupValvulas(id, ativar, senha, ouvinte);
            } catch (java.io.IOException ex) {
                falha = ex.getMessage();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                falha = "Interrompido.";
            }
            var est = estado;
            String ff = falha;
            Platform.runLater(() -> {
                enviarSetupTodas.setDisable(false);
                retirarSetupTodas.setDisable(false);
                String hora = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                if (est == null) {
                    estadoSetupTodas.setText("Falhou às " + hora + ": " + ff);
                    log.registrar(null, "Falha no comando de modo setup: " + ff, null, LogEventos.Tipo.ERRO);
                    erro("Não consegui enviar o comando", ff);
                    return;
                }
                if (est.isEmpty()) {
                    estadoSetupTodas.setText("Comando enviado às " + hora + ", mas o mestre não confirmou na página. Confira no mestre.");
                    log.registrar(null, acao + " (sem confirmação)", "mestre " + id, LogEventos.Tipo.ALERTA);
                } else if (est.get() == ativar) {
                    estadoSetupTodas.setText(acao + " às " + hora + " (confirmado pelo mestre).");
                    log.registrar(null, acao, "mestre " + id, LogEventos.Tipo.OK);
                } else {
                    String msg = ativar
                            ? "O mestre não ativou o modo setup (nenhuma válvula válida cadastrada ou sincronização pendente)."
                            : "O mestre ainda mostra o modo setup ativo.";
                    estadoSetupTodas.setText(msg + " " + hora);
                    log.registrar(null, msg, "mestre " + id, LogEventos.Tipo.ALERTA);
                }
            });
        });
    }

    /** Guarda os ciclos lidos de uma válvula e mostra no card. */
    void registrarCiclos(br.com.wbm.controlar.core.InfoValvulaWifi info) {
        ciclosLidos.put(info.valvula(), info);
        try {
            java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).node("ciclos")
                    .put("v" + info.valvula(), info.gravar());
        } catch (RuntimeException e) {
            // vale só nesta sessão
        }
        cards.stream().filter(c -> c.no() == info.valvula()).forEach(c -> c.mostrarCiclos(info));
    }

    private static boolean lerPreferencia(String chave) {
        try {
            return java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).getBoolean(chave, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void salvarPreferencia(String chave, boolean valor) {
        try {
            java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).putBoolean(chave, valor);
        } catch (RuntimeException e) {
            // Sem onde salvar: vale só nesta sessão.
        }
    }

    private void atualizarBotaoPaineis(boolean visiveis) {
        botaoPaineis.setText(visiveis ? "▾  Ocultar controle e log" : "▴  Mostrar controle e log");
    }

    private void atualizarBotaoTema() {
        Tema outro = Tema.atual().outro();
        String icone = outro == Tema.CLARO ? "☀" : "☾";
        botaoTema.setText(menuRecolhido ? icone : icone + "  Usar " + outro.nome().toLowerCase());
    }

    private static Label titulo(String texto) {
        Label l = new Label(texto);
        l.getStyleClass().add("painel-titulo");
        return l;
    }

    private static VBox campo(String rotulo, javafx.scene.Node controle) {
        Label l = new Label(rotulo);
        l.getStyleClass().add("rotulo-campo");
        return new VBox(4, l, controle);
    }

    /** Escolhe a válvula do painel de controle e destaca o card dela. */
    private void selecionar(int no) {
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
            CardValvula card = new CardValvula(no, series.get(no), s -> series.put(este, s), c -> selecionar(c.no()));
            card.mostrarCiclos(servico != null ? ciclosLidos.get(no) : null);
            card.mostrarSinal(sinais.get(no));
            cards.add(card);
        }
        grade.getChildren().setAll(cards);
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
            painelFirmware.mostrar(null);
            infoFirmware.setText("-");
            habilitarCampos(true);
            conectar.setText("Conectar");
            conectar.getStyleClass().setAll("button", "botao-ok");
            controle.definirHabilitado(false);
            atualizarStatusControle();
            log.registrar(null, "Desconectado do mestre", null, LogEventos.Tipo.INFO);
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

                    @Override
                    public void aoLerFirmware(VersoesFirmware versoes) {
                        Platform.runLater(() -> mostrarFirmware(versoes));
                    }
                });
        painelFirmware.definirQuantidade(quantidade.getValue());
        habilitarCampos(false);
        controle.definirQuantidade(quantidade.getValue());
        controle.definirHabilitado(true);
        mestreRespondendo = true;
        infoId.setText(String.valueOf(cfg.deviceId()));
        infoFuncao.setText("FC" + cfg.funcao().rotulo() + " · " + mapa.versao());
        infoValvulas.setText(String.valueOf(quantidade.getValue()));
        log.registrar(null, "Conectando em " + cfg.porta(), "ID " + cfg.deviceId(), LogEventos.Tipo.INFO);
        conectar.setText("Desconectar");
        cards.forEach(c -> c.mostrarCiclos(ciclosLidos.get(c.no())));
        conectar.getStyleClass().setAll("button", "botao-perigo");
        ciclo.setDisable(false);
        servico.iniciar();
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
        infoResumo.setText(ok + " ok · " + comErro + " erro · " + semCom + " offline");
        ultima.setText("Última leitura " + v.tempoRespostaMs() + " ms");
        ultima.getStyleClass().setAll("label");
    }

    /** Versões de firmware lidas do mestre: cards, página Firmware, painel do mestre, log e ciclo. */
    void mostrarFirmware(VersoesFirmware v) {
        if (servico == null) {
            return; // chegou depois de desconectar
        }
        VersoesFirmware antes = versoesAtuais;
        versoesAtuais = v;
        cards.forEach(c -> c.mostrarFirmware(v));
        painelFirmware.mostrar(v);
        if (cicloAtual != null) {
            cicloAtual.registrarFirmware(v);
        }
        int n = cards.size();
        if (!v.suportado()) {
            infoFirmware.setText("mestre sem suporte");
            if (antes == null) {
                log.registrar(null, "O firmware do mestre não informa as versões", "30300–30370", LogEventos.Tipo.INFO);
            }
            return;
        }
        int antigas = v.contar(VersoesFirmware.Status.DESATUALIZADA, n);
        infoFirmware.setText("mestre " + v.versaoMestreTexto() + (antigas > 0 ? " · " + antigas + " válvula(s) desatualizada(s)" : ""));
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
        DialogoCiclo d = new DialogoCiclo(cena.getWindow(), cards.size(), series, ultimoOperador, ultimaPasta);
        Tema.aplicar(d);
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
        log.registrar(null, "Ciclo encerrado: " + motivo.texto(), null, LogEventos.Tipo.INFO);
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
        Tema.aplicar(a);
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
        configuracao.definirEditavel(habilitar);
    }

    private static void erro(String titulo, String mensagem) {
        Alert a = new Alert(Alert.AlertType.ERROR, mensagem);
        a.setHeaderText(titulo);
        Tema.aplicar(a);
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
