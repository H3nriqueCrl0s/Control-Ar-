package br.com.wbm.controlar.app;

import br.com.wbm.controlar.comms.AtualizadorValvula;
import br.com.wbm.controlar.comms.RedeWifi;
import br.com.wbm.controlar.comms.RedeWifiSimulada;
import br.com.wbm.controlar.core.ConfiguracaoSerial;
import br.com.wbm.controlar.core.InfoValvulaWifi;
import br.com.wbm.controlar.core.MapaRegistradores;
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
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Janela do ControlAR Monitor: menu lateral (Mestre 1, 2 e 3, Firmware, Configurações) e barra de estado.
 * Cada mestre é uma {@link SessaoMestre} com sua própria leitura, cards, controle e log; todos leem ao mesmo tempo.
 * O Wi-Fi do PC (sinal, modo setup, firmware das válvulas) atende um mestre por vez.
 */
public final class JanelaPrincipal extends Application {
    static final String SIMULADOR = "Simulador (sem hardware)";
    static final int MESTRES = 3;
    static final String PREF_MENU = "menuRecolhido";
    static final String PREF_PAINEIS = "paineisOcultos";

    final ToggleGroup menu = new ToggleGroup();
    final StackPane paginas = new StackPane();
    final PainelFirmware painelFirmware = new PainelFirmware();
    private final Button botaoTema = new Button();
    private final Button recolher = new Button("«");
    private boolean menuRecolhido;
    final List<SessaoMestre> sessoes = new ArrayList<>();
    private final List<ToggleButton> itensMestre = new ArrayList<>();
    private final List<Label> pontosMestre = new ArrayList<>();
    /** Mestre da última página aberta: é o usado na página Firmware e na barra de estado. */
    SessaoMestre ativa;
    private final StackPane rodapeMestre = new StackPane();
    private final ComboBox<SessaoMestre> mestreFw = new ComboBox<>();
    private final Label tituloVersoes = titulo("Versões de firmware");

    PainelConfiguracao configuracao;
    Scene cena;
    MapaRegistradores mapa;
    PainelAtualizacaoFirmware firmware;
    final Button enviarSetupTodas = new Button("Enviar modo setup a todas");
    final Button retirarSetupTodas = new Button("Retirar modo setup");
    final Label estadoSetupTodas = new Label("O mestre precisa estar em modo setup (rede CONTROLADOR_<ID>).");
    Alert ultimoAviso;
    Path ultimaPasta = DialogoCiclo.pastaPadrao();
    /** O Wi-Fi do PC só entra numa rede por vez. */
    private final AtomicBoolean wifiOcupado = new AtomicBoolean();
    /** Próxima leitura automática do sinal (nula = desligada). */
    private java.time.LocalDateTime proximaSinalAuto;
    private boolean sinalAutoRodando;
    /** Mestre cujo Wi-Fi o sinal automático está lendo agora (o PC só fica numa rede por vez). */
    private SessaoMestre sinalAutoLendo;
    /** Modo exibição (painel de TV): só os cards, trocando de mestre conectado a cada {@link #SEGUNDOS_EXIBICAO} s. */
    final javafx.beans.property.BooleanProperty modoExibicao = new javafx.beans.property.SimpleBooleanProperty();
    static final int SEGUNDOS_EXIBICAO = 10;
    private static final java.time.format.DateTimeFormatter DATA_HORA_EXIBICAO =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm:ss");
    private int segundosNoMestre;
    private boolean cheiaAntesDaExibicao;
    private Stage palco;
    private javafx.scene.Node menuLateral;
    private javafx.scene.Node barraEstado;
    private final javafx.animation.Timeline relogioExibicao = new javafx.animation.Timeline(
            new javafx.animation.KeyFrame(javafx.util.Duration.seconds(1), e -> passoExibicao()));

    @Override
    public void start(Stage palco) {
        this.palco = palco;
        try {
            mapa = MapaRegistradores.localizar();
        } catch (IOException | IllegalArgumentException e) {
            erro("Mapa de registradores inválido", e.getMessage() + "\nUsando o mapa padrão.");
            mapa = MapaRegistradores.padrao();
        }
        configuracao = new PainelConfiguracao(mapa,
                chance -> sessoes.forEach(s -> { if (s.simulador != null) s.simulador.definirChanceTimeout(chance); }),
                desligado -> sessoes.forEach(s -> { if (s.simulador != null) s.simulador.definirMestreDesligado(desligado); }));
        for (int n = 1; n <= MESTRES; n++) {
            sessoes.add(new SessaoMestre(n, this));
        }
        ativa = sessoes.getFirst();

        VBox paginaConfig = new VBox(10, titulo("Configurações"), configuracao);
        paginaConfig.getStyleClass().add("painel");
        VBox.setVgrow(configuracao, Priority.ALWAYS);
        StackPane envoltoConfig = new StackPane(paginaConfig);
        envoltoConfig.setPadding(new Insets(16));

        // --- Página Firmware (sempre sobre um mestre escolhido) ---
        mestreFw.getItems().setAll(sessoes);
        mestreFw.setConverter(new StringConverter<>() {
            @Override
            public String toString(SessaoMestre s) {
                return s == null ? "" : s.rotulo() + (s.conectado() ? "" : " (desconectado)");
            }

            @Override
            public SessaoMestre fromString(String t) {
                return null;
            }
        });
        mestreFw.setValue(ativa);
        mestreFw.valueProperty().addListener((o, a, n) -> {
            if (n != null && n != ativa) {
                usarMestre(n);
            }
        });
        Label rotuloMestreFw = new Label("Mestre desta página");
        rotuloMestreFw.getStyleClass().add("rotulo-campo");
        Label dicaMestreFw = new Label("Versões, modo setup e ciclos lidos usam este mestre.");
        dicaMestreFw.getStyleClass().add("config-dica");
        HBox linhaMestreFw = new HBox(10, rotuloMestreFw, mestreFw, dicaMestreFw);
        linhaMestreFw.setAlignment(Pos.CENTER_LEFT);
        linhaMestreFw.getStyleClass().add("painel");

        VBox paginaFw = new VBox(10, tituloVersoes, painelFirmware);
        paginaFw.getStyleClass().add("painel");
        paginaFw.setPrefHeight(470);
        paginaFw.setMinHeight(Region.USE_PREF_SIZE);
        VBox.setVgrow(painelFirmware, Priority.ALWAYS);
        firmware = new PainelAtualizacaoFirmware(() -> cena.getWindow(), () -> ativa.log, () -> ultimaPasta,
                () -> ativa.conectado(), no -> ativa.valvulaOnline(no),
                Boolean.getBoolean("controlar.firmware.simulado"), this::registrarCiclos);
        firmware.reservarWifi = this::reservarWifi;
        firmware.liberarWifi = this::liberarWifi;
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
        VBox conteudoFw = new VBox(14, linhaMestreFw, paginaFw, paginaSetup, firmware);
        conteudoFw.setPadding(new Insets(16));
        javafx.scene.control.ScrollPane envoltoFw = new javafx.scene.control.ScrollPane(conteudoFw);
        envoltoFw.setFitToWidth(true);
        List<javafx.scene.Node> todas = new ArrayList<>();
        sessoes.forEach(s -> todas.add(s.pagina));
        todas.add(envoltoFw);
        todas.add(envoltoConfig);
        paginas.getChildren().setAll(todas);

        // --- Menu lateral ---
        // Logo WBM Technology: a imagem vem do tema (-fx-image em tema-claro.css / tema-escuro.css).
        javafx.scene.image.ImageView icone = new javafx.scene.image.ImageView();
        icone.getStyleClass().add("logo-wbm");
        icone.setFitWidth(150);
        icone.setPreserveRatio(true);
        icone.setSmooth(true);
        Label nome = new Label("ControlAR");
        nome.getStyleClass().add("logo-nome");
        Label sub = new Label("MONITOR");
        sub.getStyleClass().add("logo-sub");
        nome.setMinWidth(Region.USE_PREF_SIZE);
        HBox nomeApp = new HBox(6, nome, sub);
        nomeApp.setAlignment(Pos.BASELINE_LEFT);
        nomeApp.setPadding(new Insets(0, 4, 14, 6));
        HBox logo = new HBox(8, icone);
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.setPadding(new Insets(0, 4, 10, 4));
        for (SessaoMestre s : sessoes) {
            ToggleButton item = itemMenu("M" + s.numero, s.rotulo(), s.pagina);
            Label ponto = new Label("●");
            ponto.getStyleClass().addAll("ponto", "ponto-desligado");
            item.setGraphic(ponto);
            item.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
            item.setGraphicTextGap(8);
            item.addEventHandler(javafx.event.ActionEvent.ACTION, e -> usarMestre(s));
            itensMestre.add(item);
            pontosMestre.add(ponto);
        }
        ToggleButton itemFw = itemMenu("⬆", "Firmware", envoltoFw);
        ToggleButton itemConfig = itemMenu("⚙", "Configurações", envoltoConfig);
        itensMestre.getFirst().setSelected(true);
        mostrarPagina(ativa.pagina);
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
        Label separador = new Label("MESTRES");
        separador.getStyleClass().add("logo-sub");
        separador.setPadding(new Insets(0, 4, 2, 6));
        VBox lateral = new VBox(6);
        lateral.getChildren().add(logo);
        lateral.getChildren().add(nomeApp);
        lateral.getChildren().add(separador);
        lateral.getChildren().addAll(itensMestre);
        Region respiro = new Region();
        respiro.setMinHeight(10);
        lateral.getChildren().addAll(respiro, itemFw, itemConfig, espacoMenu, botaoTema, versao);
        lateral.getStyleClass().add("lateral");
        lateral.setPadding(new Insets(18, 12, 14, 12));
        List<ToggleButton> itens = new ArrayList<>(itensMestre);
        itens.add(itemFw);
        itens.add(itemConfig);
        Runnable aplicarMenu = () -> {
            boolean r = menuRecolhido;
            lateral.setPrefWidth(r ? 64 : 240);
            lateral.setMinWidth(r ? 64 : 240);
            lateral.setMaxWidth(r ? 64 : 240);
            lateral.setPadding(r ? new Insets(18, 8, 14, 8) : new Insets(18, 12, 14, 12));
            for (javafx.scene.Node n : List.of(icone, nomeApp, espacoLogo, versao, separador)) {
                n.setVisible(!r);
                n.setManaged(!r);
            }
            for (ToggleButton b : itens) {
                aplicarTextoItem(b);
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
        rodapeMestre.setAlignment(Pos.CENTER_LEFT);
        HBox rodape = new HBox(16, rodapeMestre, espaco, infoMapa);
        rodape.setAlignment(Pos.CENTER_LEFT);
        rodape.setPadding(new Insets(6, 12, 6, 12));
        rodape.getStyleClass().add("barra-estado");
        usarMestre(ativa);

        for (SessaoMestre s : sessoes) {
            s.sinalAuto.selectedProperty().bindBidirectional(configuracao.sinalAuto.selectedProperty());
        }
        configuracao.sinalAuto.selectedProperty().addListener((o, a, n) -> {
            reprogramarSinalAuto();
            ativa.log.registrar(null, n ? "Sinal automático ligado" : "Sinal automático desligado",
                    n ? "a cada " + configuracao.sinalAutoMin.getValue() + " min" : null, LogEventos.Tipo.INFO);
        });
        configuracao.sinalAutoMin.valueProperty().addListener((o, a, n) -> reprogramarSinalAuto());
        reprogramarSinalAuto();
        javafx.animation.Timeline relogioSinal = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.seconds(10), e -> verificarSinalAuto()));
        relogioSinal.setCycleCount(javafx.animation.Animation.INDEFINITE);
        relogioSinal.play();

        BorderPane raiz = new BorderPane(paginas, null, null, rodape, lateral);
        menuLateral = lateral;
        barraEstado = rodape;
        lateral.managedProperty().bind(lateral.visibleProperty());
        rodape.managedProperty().bind(rodape.visibleProperty());
        for (SessaoMestre s : sessoes) {
            s.exibicao.selectedProperty().bindBidirectional(modoExibicao);
        }
        relogioExibicao.setCycleCount(javafx.animation.Animation.INDEFINITE);
        modoExibicao.addListener((o, a, n) -> aplicarExibicao(n));
        // Tamanho cabe na tela do PC (notebook 1366x768 inclusive) e a janela abre maximizada.
        javafx.geometry.Rectangle2D tela = javafx.stage.Screen.getPrimary().getVisualBounds();
        cena = new Scene(raiz, Math.min(1480, tela.getWidth()), Math.min(940, tela.getHeight()));
        Tema.aplicar(cena);
        palco.setTitle("ControlAR Monitor " + Versao.atual());
        for (int lado : new int[] {32, 64, 256}) {
            var url = JanelaPrincipal.class.getResource("icone-" + lado + ".png");
            if (url != null) {
                palco.getIcons().add(new javafx.scene.image.Image(url.toExternalForm()));
            }
        }
        palco.setScene(cena);
        palco.setMinWidth(Math.min(900, tela.getWidth()));
        palco.setMinHeight(Math.min(600, tela.getHeight()));
        palco.setMaximized(true);
        // F11 liga/desliga a tela cheia (Esc também sai).
        palco.setFullScreenExitHint("Tela cheia: F11 ou Esc para sair");
        cena.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE && modoExibicao.get()) {
                modoExibicao.set(false);
                e.consume();
            } else if (modoExibicao.get() && (e.getCode() == javafx.scene.input.KeyCode.LEFT
                    || e.getCode() == javafx.scene.input.KeyCode.RIGHT)) {
                paginaExibicao(e.getCode() == javafx.scene.input.KeyCode.RIGHT ? +1 : -1);
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.F11) {
                palco.setFullScreen(!palco.isFullScreen());
                e.consume();
            }
        });
        palco.fullScreenProperty().addListener((o, a, cheia) -> {
            if (!cheia && modoExibicao.get()) {
                modoExibicao.set(false); // Esc do JavaFX saiu da tela cheia: sai da exibição também
            }
        });
        palco.show();
        if (Boolean.getBoolean("controlar.telacheia")) {
            palco.setFullScreen(true); // -Dcontrolar.telacheia=true abre direto em tela cheia
        }
        if (Boolean.getBoolean("controlar.autoconectar")) {
            Platform.runLater(this::alternarConexao); // demonstração: conecta ao abrir
        }
        if (Boolean.getBoolean("controlar.exibicao")) {
            Platform.runLater(() -> modoExibicao.set(true)); // -Dcontrolar.exibicao=true abre direto no modo exibição
        }
    }

    // --- Modo exibição ---

    private void aplicarExibicao(boolean ligar) {
        menuLateral.setVisible(!ligar);
        barraEstado.setVisible(!ligar);
        sessoes.forEach(s -> s.definirExibicao(ligar));
        if (ligar) {
            cheiaAntesDaExibicao = palco.isFullScreen();
            palco.setFullScreenExitHint("Modo exibição: Esc para sair");
            palco.setFullScreen(true);
            List<SessaoMestre> fila = mestresExibicao();
            if (!fila.isEmpty() && !fila.contains(ativa)) {
                mostrarMestre(fila.getFirst());
            } else {
                mostrarMestre(ativa);
            }
            segundosNoMestre = 0;
            atualizarTituloExibicao();
            relogioExibicao.play();
            ativa.log.registrar(null, "Modo exibição ligado", "troca a cada " + SEGUNDOS_EXIBICAO + " s", LogEventos.Tipo.INFO);
        } else {
            relogioExibicao.stop();
            palco.setFullScreenExitHint("Tela cheia: F11 ou Esc para sair");
            if (!cheiaAntesDaExibicao && palco.isFullScreen()) {
                palco.setFullScreen(false);
            }
            ativa.log.registrar(null, "Modo exibição desligado", null, LogEventos.Tipo.INFO);
        }
    }

    /** Mestres que entram no revezamento: só os conectados, na ordem 1, 2, 3. */
    private List<SessaoMestre> mestresExibicao() {
        return sessoes.stream().filter(SessaoMestre::conectado).toList();
    }

    private void mostrarMestre(SessaoMestre s) {
        int i = sessoes.indexOf(s);
        itensMestre.get(i).setSelected(true);
        mostrarPagina(s.pagina);
        usarMestre(s);
        s.mostrarPaginaExibicao(0);
    }

    private void passoExibicao() {
        segundosNoMestre++;
        if (segundosNoMestre >= SEGUNDOS_EXIBICAO) {
            paginaExibicao(+1);
            return;
        }
        ativa.ajustarExibicao();
        atualizarTituloExibicao();
    }

    /**
     * Avança (+1) ou volta (-1) uma página do modo exibição: páginas do mesmo mestre e depois o próximo
     * (ou anterior) mestre conectado. Usado pelo relógio de 10 s e pelas setas; sempre zera a contagem.
     */
    void paginaExibicao(int direcao) {
        if (!modoExibicao.get()) {
            return;
        }
        segundosNoMestre = 0;
        List<SessaoMestre> fila = mestresExibicao();
        int p = ativa.paginaExibicao + direcao;
        if (p >= 0 && p < ativa.paginasExibicao) {
            ativa.mostrarPaginaExibicao(p); // mesmo mestre, outra página de válvulas
        } else if (fila.isEmpty()) {
            ativa.mostrarPaginaExibicao(direcao > 0 ? 0 : Math.max(0, ativa.paginasExibicao - 1));
        } else {
            int i = fila.indexOf(ativa);
            int n = fila.size();
            int j = i < 0 ? (direcao > 0 ? 0 : n - 1) : Math.floorMod(i + direcao, n);
            SessaoMestre s = fila.get(j);
            mostrarMestre(s);
            if (direcao < 0) {
                s.mostrarPaginaExibicao(Math.max(0, s.paginasExibicao - 1)); // voltando: última página do mestre
            }
        }
        atualizarTituloExibicao();
    }

    private void atualizarTituloExibicao() {
        List<SessaoMestre> fila = mestresExibicao();
        String t = ativa.rotulo();
        if (ativa.paginasExibicao > 1) {
            t += "  ·  válvulas " + (ativa.paginaExibicao + 1) + "/" + ativa.paginasExibicao;
        }
        int falta = SEGUNDOS_EXIBICAO - segundosNoMestre;
        if (!ativa.conectado()) {
            t += fila.isEmpty() ? "  ·  nenhum mestre conectado" : "  ·  desconectado";
        } else if (ativa.paginaExibicao + 1 < ativa.paginasExibicao) {
            t += "  ·  próxima página em " + falta + " s";
        } else if (fila.size() > 1) {
            SessaoMestre prox = fila.get((fila.indexOf(ativa) + 1) % fila.size());
            t += "  ·  Mestre " + prox.numero + " em " + falta + " s";
        } else if (ativa.paginasExibicao > 1) {
            t += "  ·  página 1 em " + falta + " s";
        }
        ativa.tituloExibicao.setText(t);
        ativa.relogioExibicao.setText(java.time.LocalDateTime.now().format(DATA_HORA_EXIBICAO));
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

    private void aplicarTextoItem(ToggleButton b) {
        String[] t = (String[]) b.getUserData();
        boolean mestre = itensMestre.contains(b);
        b.setText(menuRecolhido ? t[0] : (mestre ? t[1] : t[0] + "   " + t[1]));
        b.setTooltip(menuRecolhido ? new javafx.scene.control.Tooltip(t[1]) : null);
    }

    private void mostrarPagina(javafx.scene.Node pagina) {
        paginas.getChildren().forEach(n -> n.setVisible(n == pagina));
    }

    /** Escolhe o mestre usado na página Firmware e na barra de estado. */
    void usarMestre(SessaoMestre s) {
        ativa = s;
        if (mestreFw.getValue() != s) {
            mestreFw.setValue(s);
        }
        rodapeMestre.getChildren().setAll(s.rodape);
        tituloVersoes.setText("Versões de firmware · Mestre " + s.numero);
        painelFirmware.definirQuantidade(s.quantidade.getValue());
        painelFirmware.mostrar(s.versoesAtuais);
        painelFirmware.mostrarVersaoWeb(s.versaoWeb);
        firmware.definirQuantidade(s.quantidade.getValue());
    }

    /** Uma sessão conectou, desconectou ou mudou de estado: menu, combo e campos da configuração. */
    void aoMudarSessao(SessaoMestre s) {
        if (configuracao == null || firmware == null) {
            return; // ainda montando a janela
        }
        int i = sessoes.indexOf(s);
        if (i >= 0 && i < itensMestre.size()) {
            ToggleButton item = itensMestre.get(i);
            ((String[]) item.getUserData())[1] = s.rotulo();
            aplicarTextoItem(item);
            Label p = pontosMestre.get(i);
            p.getStyleClass().removeAll("ponto-ok", "ponto-erro", "ponto-alerta", "ponto-desligado");
            p.getStyleClass().add("ponto-" + s.tipoEstado());
        }
        configuracao.definirEditavel(sessoes.stream().noneMatch(SessaoMestre::conectado));
        mostrarSinalAuto();
        // Reexibe o texto do combo (conectado/desconectado).
        SessaoMestre escolhido = mestreFw.getValue();
        mestreFw.getItems().setAll(sessoes);
        mestreFw.setValue(escolhido);
        if (s == ativa) {
            painelFirmware.mostrar(s.versoesAtuais);
            painelFirmware.mostrarVersaoWeb(s.versaoWeb);
        }
    }

    void aoLerFirmware(SessaoMestre s) {
        if (s == ativa) {
            painelFirmware.mostrar(s.versoesAtuais);
            painelFirmware.mostrarVersaoWeb(s.versaoWeb);
        }
    }

    void aoMudarQuantidade(SessaoMestre s) {
        if (s == ativa) {
            painelFirmware.definirQuantidade(s.quantidade.getValue());
            firmware.definirQuantidade(s.quantidade.getValue());
        }
    }

    /** Dois mestres conectados não podem ser o mesmo (mesma porta e mesmo ID). */
    void conferirConflito(SessaoMestre s, ConfiguracaoSerial cfg) {
        for (SessaoMestre o : sessoes) {
            if (o == s || !o.conectado() || o.cfgAtual == null) {
                continue;
            }
            if (o.cfgAtual.porta().equalsIgnoreCase(cfg.porta()) && o.cfgAtual.deviceId() == cfg.deviceId()) {
                throw new IllegalArgumentException("O Mestre " + o.numero + " já está conectado em " + cfg.porta()
                        + " com o ID " + cfg.deviceId() + ". Use outro ID ou outra porta.");
            }
        }
    }

    // --- Wi-Fi do PC (uma rede por vez) ---

    boolean reservarWifi() {
        return reservarWifi(false);
    }

    boolean reservarWifi(boolean silencioso) {
        if (!wifiOcupado.compareAndSet(false, true)) {
            if (silencioso) {
                return false;
            }
            erro("Wi-Fi ocupado", "O app já está usando o Wi-Fi para outro mestre ou válvula. Espere terminar e tente de novo.");
            return false;
        }
        return true;
    }

    void liberarWifi() {
        wifiOcupado.set(false);
    }

    AtualizadorValvula novoAtualizador() {
        boolean simulado = Boolean.getBoolean("controlar.firmware.simulado")
                || !System.getProperty("os.name", "").toLowerCase().contains("win");
        RedeWifi wifi = simulado ? new RedeWifiSimulada() : RedeWifi.doSistema();
        return new AtualizadorValvula(wifi, simulado ? AtualizadorValvula.envioSimulado() : AtualizadorValvula.ENVIO_REAL,
                java.time.Duration.ofSeconds(25));
    }

    // --- Sinal automático: a cada N minutos, todos os mestres conectados, um por vez ---

    private void reprogramarSinalAuto() {
        proximaSinalAuto = configuracao.sinalAuto.isSelected()
                ? java.time.LocalDateTime.now().plusMinutes(configuracao.sinalAutoMin.getValue())
                : null;
        mostrarSinalAuto();
    }

    private void mostrarSinalAuto() {
        String t = "";
        if (proximaSinalAuto != null && !sinalAutoRodando) {
            t = "auto a cada " + configuracao.sinalAutoMin.getValue() + " min · próxima "
                    + proximaSinalAuto.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        }
        for (SessaoMestre s : sessoes) {
            String ts = t;
            if (proximaSinalAuto != null && sinalAutoRodando) {
                SessaoMestre l = sinalAutoLendo;
                ts = l == null ? "auto: lendo…"
                        : l == s ? "auto: lendo este mestre (Wi-Fi " + br.com.wbm.controlar.comms.LeitorDashboardMestre.ssid(s.idAtual()) + ")…"
                        : "auto: Wi-Fi no Mestre " + l.numero + ", este vem na fila";
            }
            s.infoSinalAuto.setText(ts);
            s.infoSinalAuto.setVisible(!ts.isEmpty() && s.conectado());
        }
    }

    void verificarSinalAuto() {
        mostrarSinalAuto();
        if (proximaSinalAuto == null || sinalAutoRodando || java.time.LocalDateTime.now().isBefore(proximaSinalAuto)) {
            return;
        }
        List<SessaoMestre> fila = new ArrayList<>(sessoes.stream().filter(SessaoMestre::conectado).toList());
        if (fila.isEmpty()) {
            reprogramarSinalAuto();
            return;
        }
        if (wifiOcupado.get()) {
            proximaSinalAuto = java.time.LocalDateTime.now().plusMinutes(1); // Wi-Fi em uso: tenta daqui a 1 min
            mostrarSinalAuto();
            return;
        }
        sinalAutoRodando = true;
        mostrarSinalAuto();
        proximoDaFila(fila);
    }

    private void proximoDaFila(List<SessaoMestre> fila) {
        if (fila.isEmpty()) {
            sinalAutoRodando = false;
            sinalAutoLendo = null;
            reprogramarSinalAuto();
            return;
        }
        SessaoMestre s = fila.removeFirst();
        if (!s.conectado()) {
            proximoDaFila(fila);
            return;
        }
        sinalAutoLendo = s;
        mostrarSinalAuto();
        s.atualizarSinal(true, () -> proximoDaFila(fila));
    }

    // --- Atalhos para o mestre ativo (usados pela página Firmware e pelas demonstrações) ---

    void alternarConexao() {
        ativa.alternarConexao();
    }

    void atualizarSinal() {
        ativa.atualizarSinal();
    }

    /** Ciclos lidos na página Firmware: vão para o mestre escolhido nela. */
    void registrarCiclos(InfoValvulaWifi info) {
        ativa.registrarCiclos(info);
    }

    /** Pelo Wi-Fi do mestre em modo setup, manda (ou retira) todas as válvulas cadastradas para modo setup. */
    void comandarSetupTodas(boolean ativar) {
        SessaoMestre s = ativa;
        String senha = configuracao.senhaMestre.getText();
        int id;
        try {
            id = s.idAtual();
        } catch (NumberFormatException e) {
            erro("Device ID inválido", "Preencha o Device ID do Mestre " + s.numero + ".");
            return;
        }
        String texto = ativar
                ? "Mandar TODAS as válvulas cadastradas no mestre " + id + " (Mestre " + s.numero + ") para modo setup?\n\n"
                  + "Elas param de operar normalmente e abrem a rede VALVULA_<n> até você retirar o modo setup.\n"
                  + "O app vai entrar na rede CONTROLADOR_" + id + " por alguns segundos e depois voltar."
                : "Retirar o modo setup de todas as válvulas do mestre " + id + " (Mestre " + s.numero + ")?\n\n"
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
        if (!reservarWifi()) {
            return;
        }
        var cmd = novoAtualizador();
        enviarSetupTodas.setDisable(true);
        retirarSetupTodas.setDisable(true);
        LogEventos log = s.log;
        String acao = ativar ? "Modo setup enviado a todas as válvulas" : "Modo setup retirado das válvulas";
        log.registrar(null, ativar ? "Enviando modo setup às válvulas" : "Retirando modo setup das válvulas",
                "CONTROLADOR_" + id, LogEventos.Tipo.INFO);
        var ouvinte = new AtualizadorValvula.Ouvinte() {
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
            } catch (IOException ex) {
                falha = ex.getMessage();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                falha = "Interrompido.";
            } finally {
                liberarWifi();
            }
            var est = estado;
            String ff = falha;
            Platform.runLater(() -> {
                enviarSetupTodas.setDisable(false);
                retirarSetupTodas.setDisable(false);
                String hora = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                String quem = "Mestre " + s.numero + " (ID " + id + "): ";
                if (est == null) {
                    estadoSetupTodas.setText(quem + "falhou às " + hora + ": " + ff);
                    log.registrar(null, "Falha no comando de modo setup: " + ff, null, LogEventos.Tipo.ERRO);
                    erro("Não consegui enviar o comando", ff);
                    return;
                }
                if (est.isEmpty()) {
                    estadoSetupTodas.setText(quem + "comando enviado às " + hora + ", mas o mestre não confirmou na página. Confira no mestre.");
                    log.registrar(null, acao + " (sem confirmação)", "mestre " + id, LogEventos.Tipo.ALERTA);
                } else if (est.get() == ativar) {
                    estadoSetupTodas.setText(quem + acao.substring(0, 1).toLowerCase() + acao.substring(1) + " às " + hora + " (confirmado pelo mestre).");
                    log.registrar(null, acao, "mestre " + id, LogEventos.Tipo.OK);
                } else {
                    String msg = ativar
                            ? "o mestre não ativou o modo setup (nenhuma válvula válida cadastrada ou sincronização pendente)."
                            : "o mestre ainda mostra o modo setup ativo.";
                    estadoSetupTodas.setText(quem + msg + " " + hora);
                    log.registrar(null, msg, "mestre " + id, LogEventos.Tipo.ALERTA);
                }
            });
        });
    }

    static boolean lerPreferencia(String chave) {
        try {
            return java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).getBoolean(chave, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    static void salvarPreferencia(String chave, boolean valor) {
        try {
            java.util.prefs.Preferences.userNodeForPackage(JanelaPrincipal.class).putBoolean(chave, valor);
        } catch (RuntimeException e) {
            // Sem onde salvar: vale só nesta sessão.
        }
    }

    private void atualizarBotaoTema() {
        Tema outro = Tema.atual().outro();
        String icone = outro == Tema.CLARO ? "☀" : "☾";
        botaoTema.setText(menuRecolhido ? icone : icone + "  Usar " + outro.nome().toLowerCase());
    }

    static Label titulo(String texto) {
        Label l = new Label(texto);
        l.getStyleClass().add("painel-titulo");
        return l;
    }

    /** Aviso que não bloqueia a leitura (o ciclo pode terminar no meio de uma atualização da tela). */
    void aviso(Alert.AlertType tipo, String titulo, String texto) {
        Alert a = new Alert(tipo, texto);
        a.setHeaderText(titulo);
        a.initOwner(cena.getWindow());
        Tema.aplicar(a);
        ultimoAviso = a;
        a.show();
    }

    static void erro(String titulo, String mensagem) {
        Alert a = new Alert(Alert.AlertType.ERROR, mensagem);
        a.setHeaderText(titulo);
        Tema.aplicar(a);
        a.showAndWait();
    }

    @Override
    public void stop() {
        sessoes.forEach(SessaoMestre::fechar);
    }
}
