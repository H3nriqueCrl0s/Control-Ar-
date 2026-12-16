package br.com.wbm.controlar.app;

import br.com.wbm.controlar.comms.AtualizadorValvula;
import br.com.wbm.controlar.comms.EnvioFirmware;
import br.com.wbm.controlar.comms.RedeWifi;
import br.com.wbm.controlar.comms.RedeWifiSimulada;
import br.com.wbm.controlar.core.ArquivoFirmware;
import br.com.wbm.controlar.core.HistoricoFirmware;
import br.com.wbm.controlar.core.InfoValvulaWifi;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * Tela "Firmware": envia um .bin para uma válvula em modo setup pelo Wi-Fi dela (rede VALVULA_n).
 * O app não consegue pôr a válvula em setup (o mestre recusa o setpoint 200 pelo Modbus); o
 * operador faz isso antes, pela página do mestre ou na própria válvula.
 */
final class PainelAtualizacaoFirmware extends VBox {
    /** Senha que o firmware da válvula usa no ponto de acesso do modo setup (setup.ino). */
    static final String SENHA_PADRAO = "wbm_technology";
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Supplier<Window> janela;
    private final Supplier<LogEventos> log;
    private final Supplier<Path> pasta;
    private final BooleanSupplier conectadoAoMestre;
    private final IntPredicate valvulaOnline;
    private final RedeWifi wifi;
    private final AtualizadorValvula atualizador;
    private final java.util.function.Consumer<InfoValvulaWifi> aoLerCiclos;
    final Button lerCiclos = new Button("Ler ciclos da válvula");
    final Button sairSetup = new Button("Sair do modo setup");
    final Button sairSetupTodas = new Button("Sair do setup de todas…");

    final ComboBox<Integer> valvula = new ComboBox<>();
    final PasswordField senha = new PasswordField();
    final Button escolher = new Button("Escolher arquivo .bin…");
    final Button procurar = new Button("Procurar rede");
    final Button atualizar = new Button("⬆  Atualizar válvula");
    final Button cancelar = new Button("Cancelar");
    private final Label arquivoNome = new Label("Nenhum arquivo escolhido");
    private final Label arquivoInfo = new Label("");
    private final Label arquivoStatus = new Label("");
    private final Label redeStatus = new Label("");
    private final Label redeAtual = new Label("");
    private final Label etapa = new Label("Escolha o arquivo e a válvula.");
    private final ProgressBar barra = new ProgressBar(0);
    private final VBox historico = new VBox(4);
    private final Label historicoVazio = new Label("Nada feito nesta sessão.");
    private ArquivoFirmware arquivo;
    private boolean ocupado;
    /** O Wi-Fi do PC atende uma operação por vez (a janela troca estes ganchos). */
    java.util.function.BooleanSupplier reservarWifi = () -> true;
    Runnable liberarWifi = () -> { };
    private File ultimaPastaBin;

    PainelAtualizacaoFirmware(Supplier<Window> janela, Supplier<LogEventos> log, Supplier<Path> pasta,
                              BooleanSupplier conectadoAoMestre, IntPredicate valvulaOnline, boolean simulado,
                              java.util.function.Consumer<InfoValvulaWifi> aoLerCiclos) {
        this.aoLerCiclos = aoLerCiclos;
        this.janela = janela;
        this.log = log;
        this.pasta = pasta;
        this.conectadoAoMestre = conectadoAoMestre;
        this.valvulaOnline = valvulaOnline;
        this.wifi = simulado ? new RedeWifiSimulada() : RedeWifi.doSistema();
        boolean envioSimulado = wifi instanceof RedeWifiSimulada;
        this.atualizador = new AtualizadorValvula(wifi,
                envioSimulado ? AtualizadorValvula.envioSimulado() : AtualizadorValvula.ENVIO_REAL,
                java.time.Duration.ofSeconds(25));

        Label titulo = new Label("Atualizar firmware de uma válvula");
        titulo.getStyleClass().add("painel-titulo");
        Label dica = new Label("Antes de começar, coloque a válvula em modo setup (pela página do mestre ou na própria "
                + "válvula). Ela cria a rede Wi-Fi VALVULA_<número>. O PC precisa ter Wi-Fi e estar perto da válvula; "
                + "durante o envio ele sai da rede atual por um ou dois minutos e depois volta sozinho.");
        dica.setWrapText(true);
        dica.getStyleClass().add("config-dica");

        // 1. Arquivo
        arquivoNome.getStyleClass().add("info-valor");
        arquivoInfo.getStyleClass().add("rotulo-campo");
        arquivoStatus.setWrapText(true);
        escolher.setOnAction(e -> escolherArquivo());
        VBox passo1 = passo("1", "Arquivo", new HBox(12, escolher, new VBox(2, arquivoNome, arquivoInfo)), arquivoStatus);
        ((HBox) passo1.getChildren().get(1)).setAlignment(Pos.CENTER_LEFT);

        // 2. Válvula
        valvula.setCellFactory(l -> new CelulaValvula());
        valvula.setButtonCell(new CelulaValvula());
        valvula.setOnAction(e -> {
            redeStatus.setText("");
            atualizarBotoes();
        });
        senha.setText(SENHA_PADRAO);
        senha.setPrefColumnCount(14);
        procurar.setOnAction(e -> procurarRede());
        GridPane g = new GridPane();
        g.setHgap(10);
        g.setVgap(8);
        lerCiclos.setOnAction(e -> lerCiclos());
        lerCiclos.setTooltip(new javafx.scene.control.Tooltip(
                "Entra na rede da válvula, lê o contador de ciclos e a versão e mostra no card. Não muda nada na válvula."));
        sairSetup.setOnAction(e -> {
            if (valvula.getValue() != null) {
                confirmarSairSetup(java.util.List.of(valvula.getValue()));
            }
        });
        sairSetup.setTooltip(new javafx.scene.control.Tooltip(
                "Entra na rede da válvula e faz o mesmo que \"Sair\" → \"SIM, INICIAR VÁLVULA\" na página dela: "
                        + "a válvula volta ao modo operação e reinicia."));
        sairSetupTodas.setOnAction(e -> procurarTodasParaSair());
        sairSetupTodas.setTooltip(new javafx.scene.control.Tooltip(
                "Procura todas as redes VALVULA_n que o PC está vendo e tira cada uma do modo setup, uma por vez."));
        g.addRow(0, rotulo("Válvula"), valvula, new HBox(8, procurar, lerCiclos), redeStatus);
        g.add(new HBox(8, sairSetup, sairSetupTodas), 2, 2, 2, 1);
        g.addRow(1, rotulo("Senha da rede"), senha);
        GridPane.setColumnSpan(senha, 1);
        Label dicaSenha = new Label("Senha padrão do modo setup da válvula. Só mude se o firmware usar outra.");
        dicaSenha.getStyleClass().add("dica-setpoint");
        g.add(dicaSenha, 2, 1, 2, 1);
        redeAtual.getStyleClass().add("rotulo-campo");
        VBox passo2 = passo("2", "Válvula em modo setup", g, redeAtual);

        // 3. Enviar
        atualizar.getStyleClass().add("botao-acento");
        atualizar.setOnAction(e -> confirmarEAtualizar());
        cancelar.setOnAction(e -> {
            atualizador.cancelar();
            etapa.setText("Cancelando…");
        });
        barra.setMaxWidth(Double.MAX_VALUE);
        barra.setPrefHeight(14);
        HBox.setHgrow(barra, Priority.ALWAYS);
        HBox linhaEnvio = new HBox(12, atualizar, cancelar);
        linhaEnvio.setAlignment(Pos.CENTER_LEFT);
        etapa.setWrapText(true);
        VBox passo3 = passo("3", "Enviar", linhaEnvio, barra, etapa);

        // Histórico
        Label tituloHist = new Label("Atualizações e leituras desta sessão");
        tituloHist.getStyleClass().add("config-titulo");
        historicoVazio.getStyleClass().add("config-dica");
        historico.getChildren().add(historicoVazio);
        Label onde = new Label();
        onde.getStyleClass().add("dica-setpoint");
        onde.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(
                () -> "Todas ficam registradas em " + pasta.get().resolve(HistoricoFirmware.ARQUIVO)));
        VBox painelHist = new VBox(8, tituloHist, historico, onde);
        painelHist.getStyleClass().add("painel");

        VBox cabecalho = new VBox(6, titulo, dica);
        if (envioSimulado) {
            Label aviso = new Label("Modo demonstração: sem o Wi-Fi do Windows, o envio é simulado e nada sai do PC.");
            aviso.getStyleClass().add("config-aviso");
            aviso.setWrapText(true);
            cabecalho.getChildren().add(aviso);
        }
        cabecalho.getStyleClass().add("painel");
        setSpacing(14);
        getChildren().addAll(cabecalho, passo1, passo2, passo3, painelHist);

        definirQuantidade(20);
        atualizarBotoes();
        mostrarRedeAtual();
    }

    void definirQuantidade(int n) {
        Integer atual = valvula.getValue();
        valvula.getItems().setAll(java.util.stream.IntStream.rangeClosed(1, n).boxed().toList());
        valvula.setValue(atual != null && atual <= n ? atual : 1);
    }

    /** Usado pela pré-visualização: escolhe um arquivo sem abrir o seletor. */
    void usarArquivo(Path caminho) {
        try {
            arquivo = ArquivoFirmware.ler(caminho);
        } catch (IOException e) {
            arquivo = null;
            arquivoNome.setText(caminho.getFileName().toString());
            arquivoInfo.setText("");
            status(arquivoStatus, "Não consegui ler o arquivo: " + e.getMessage(), false);
            atualizarBotoes();
            return;
        }
        arquivoNome.setText(arquivo.nome());
        arquivoInfo.setText(ArquivoFirmware.tamanhoLegivel(arquivo.tamanho()) + " · modificado em "
                + DATA.format(arquivo.modificado().atZone(ZoneId.systemDefault())));
        if (arquivo.valido()) {
            status(arquivoStatus, "✓ Arquivo pronto para enviar", true);
        } else {
            status(arquivoStatus, "✗ " + String.join("\n✗ ", arquivo.problemas()), false);
        }
        atualizarBotoes();
    }

    private void escolherArquivo() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Firmware da válvula");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Firmware (*.bin)", "*.bin"));
        if (ultimaPastaBin != null && ultimaPastaBin.isDirectory()) {
            fc.setInitialDirectory(ultimaPastaBin);
        }
        File f = fc.showOpenDialog(janela.get());
        if (f != null) {
            ultimaPastaBin = f.getParentFile();
            usarArquivo(f.toPath());
        }
    }

    private void procurarRede() {
        int no = valvula.getValue();
        String ssid = AtualizadorValvula.ssid(no);
        redeStatus.getStyleClass().removeAll("texto-ok", "texto-erro");
        redeStatus.setText("Procurando…");
        procurar.setDisable(true);
        Thread.ofVirtual().start(() -> {
            String texto;
            boolean ok;
            try {
                ok = atualizador.redeVisivel(no);
                texto = ok ? "✓ " + ssid + " visível" : "✗ " + ssid + " não apareceu";
            } catch (IOException e) {
                ok = false;
                texto = "✗ Wi-Fi indisponível: " + e.getMessage();
            }
            boolean fOk = ok;
            String fTexto = texto;
            Platform.runLater(() -> {
                procurar.setDisable(ocupado);
                status(redeStatus, fTexto, fOk);
                mostrarRedeAtual();
            });
        });
    }

    private void mostrarRedeAtual() {
        Thread.ofVirtual().start(() -> {
            String t;
            try {
                t = wifi.redeAtual().map(r -> "O PC está agora na rede " + r + ".").orElse("O PC não está em nenhuma rede Wi-Fi.");
            } catch (IOException e) {
                t = "Não consegui ler o Wi-Fi do PC: " + e.getMessage();
            }
            String f = t;
            Platform.runLater(() -> redeAtual.setText(f));
        });
    }

    private void confirmarEAtualizar() {
        if (arquivo == null || !arquivo.valido() || ocupado) {
            return;
        }
        int no = valvula.getValue();
        ArquivoFirmware a = arquivo;
        String texto = "Enviar " + a.nome() + " (" + ArquivoFirmware.tamanhoLegivel(a.tamanho()) + ") para a válvula "
                + no + "?\n\nA válvula " + no + " precisa estar em modo setup. O PC vai entrar na rede "
                + AtualizadorValvula.ssid(no) + " e sair da rede atual por um ou dois minutos.\n\n"
                + "Depois de gravar, a válvula reinicia sozinha.";
        ButtonType enviarBt = new ButtonType("Atualizar", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelarBt = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirma = new Alert(Alert.AlertType.CONFIRMATION, texto, enviarBt, cancelarBt);
        confirma.setHeaderText("Atualizar firmware da válvula " + no);
        confirma.initOwner(janela.get());
        Tema.aplicar(confirma);
        if (confirma.showAndWait().orElse(cancelarBt) != enviarBt) {
            return;
        }
        executar(no, a, senha.getText());
    }

    /** Roda a atualização fora da thread da tela. */
    void executar(int no, ArquivoFirmware a, String senhaRede) {
        if (!reservarWifi.getAsBoolean()) {
            return;
        }
        ocupado = true;
        atualizarBotoes();
        barra.setProgress(0);
        etapa.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta");
        log.get().registrar(no, "Atualização de firmware iniciada", a.nome(), LogEventos.Tipo.INFO);
        AtualizadorValvula.Ouvinte ouvinte = new AtualizadorValvula.Ouvinte() {
            @Override
            public void etapa(String t) {
                Platform.runLater(() -> etapa.setText(t));
            }

            @Override
            public void progresso(double f) {
                Platform.runLater(() -> barra.setProgress(f));
            }
        };
        Thread.ofVirtual().start(() -> {
            EnvioFirmware.Resultado r = null;
            String falha = null;
            try {
                r = atualizador.atualizar(no, a, senhaRede, ouvinte);
            } catch (IOException e) {
                falha = e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                falha = "Interrompido.";
            } finally {
                liberarWifi.run();
            }
            EnvioFirmware.Resultado fr = r;
            String ff = falha;
            Platform.runLater(() -> terminar(no, a, fr, ff));
        });
    }

    private void terminar(int no, ArquivoFirmware a, EnvioFirmware.Resultado r, String falha) {
        ocupado = false;
        atualizarBotoes();
        mostrarRedeAtual();
        boolean ok = r != null;
        String detalhe = ok ? (r.confirmado() ? "" : "sem confirmação da válvula") : falha;
        if (ok) {
            etapa.setText(r.mensagem() + (conectadoAoMestre.getAsBoolean()
                    ? " Aguardando a válvula voltar a responder ao mestre…" : ""));
            etapa.getStyleClass().add(r.confirmado() ? "texto-ok" : "texto-alerta");
            log.get().registrar(no, r.confirmado() ? "Firmware atualizado" : "Firmware enviado sem confirmação",
                    a.nome(), r.confirmado() ? LogEventos.Tipo.OK : LogEventos.Tipo.ALERTA);
            if (conectadoAoMestre.getAsBoolean()) {
                aguardarVolta(no);
            }
        } else {
            barra.setProgress(0);
            etapa.setText("✗ " + falha);
            etapa.getStyleClass().add("texto-erro");
            log.get().registrar(no, "Falha na atualização de firmware: " + falha, a.nome(), LogEventos.Tipo.ERRO);
        }
        String linha = HistoricoFirmware.linha(LocalDateTime.now(), no, a.nome(), a.tamanho(), ok, detalhe);
        try {
            HistoricoFirmware.registrar(pasta.get(), linha);
        } catch (IOException e) {
            log.get().registrar(no, "Não consegui gravar o histórico de firmware: " + e.getMessage(), null, LogEventos.Tipo.ALERTA);
        }
        historico.getChildren().remove(historicoVazio);
        Label item = new Label(HORA.format(LocalDateTime.now()) + "   Válvula " + String.format("%02d", no) + "   "
                + a.nome() + "   " + (ok ? (r.confirmado() ? "OK" : "enviado, sem confirmação") : "FALHOU: " + falha));
        item.getStyleClass().add(ok ? "texto-ok" : "texto-erro");
        item.setWrapText(true);
        historico.getChildren().addFirst(item);
    }

    /** Depois de reiniciar, a válvula volta a aparecer Online no card; espera até 3 minutos. */
    private void aguardarVolta(int no) {
        long inicio = System.currentTimeMillis();
        Timeline t = new Timeline();
        t.getKeyFrames().add(new KeyFrame(Duration.seconds(3), e -> {
            long passou = System.currentTimeMillis() - inicio;
            if (passou > 20_000 && valvulaOnline.test(no)) {
                t.stop();
                etapa.setText("✓ Válvula " + no + " atualizada e respondendo ao mestre de novo.");
                log.get().registrar(no, "Voltou a responder depois da atualização", null, LogEventos.Tipo.OK);
            } else if (passou > 180_000) {
                t.stop();
                etapa.setText("A válvula " + no + " ainda não voltou a responder ao mestre depois de 3 minutos. "
                        + "Confira se ela saiu do modo setup.");
                etapa.getStyleClass().add("texto-alerta");
                log.get().registrar(no, "Não voltou a responder em 3 min após a atualização", null, LogEventos.Tipo.ALERTA);
            }
        }));
        t.setCycleCount(Timeline.INDEFINITE);
        t.play();
    }

    private void lerCiclos() {
        if (ocupado) {
            return;
        }
        int no = valvula.getValue();
        String senhaRede = senha.getText();
        if (!reservarWifi.getAsBoolean()) {
            return;
        }
        ocupado = true;
        atualizarBotoes();
        barra.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        etapa.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta");
        AtualizadorValvula.Ouvinte ouvinte = new AtualizadorValvula.Ouvinte() {
            @Override
            public void etapa(String t) {
                Platform.runLater(() -> etapa.setText(t));
            }

            @Override
            public void progresso(double f) {
            }
        };
        Thread.ofVirtual().start(() -> {
            InfoValvulaWifi info = null;
            String falha = null;
            try {
                info = atualizador.lerInfo(no, senhaRede, ouvinte);
            } catch (IOException e) {
                falha = e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                falha = "Interrompido.";
            } finally {
                liberarWifi.run();
            }
            InfoValvulaWifi fi = info;
            String ff = falha;
            Platform.runLater(() -> {
                ocupado = false;
                atualizarBotoes();
                mostrarRedeAtual();
                barra.setProgress(fi == null ? 0 : 1);
                historico.getChildren().remove(historicoVazio);
                String quando = HORA.format(LocalDateTime.now());
                Label item;
                if (fi != null) {
                    String txt = String.format(java.util.Locale.forLanguageTag("pt-BR"), "%,d", fi.ciclos());
                    etapa.setText("✓ Válvula " + no + ": " + txt + " ciclos"
                            + (fi.versao().isBlank() ? "" : ", firmware " + fi.versao()) + ".");
                    etapa.getStyleClass().add("texto-ok");
                    log.get().registrar(no, "Ciclos lidos da válvula", txt, LogEventos.Tipo.OK);
                    aoLerCiclos.accept(fi);
                    item = new Label(quando + "   Válvula " + String.format("%02d", no) + "   ciclos lidos: " + txt);
                    item.getStyleClass().add("texto-ok");
                } else {
                    etapa.setText("✗ " + ff);
                    etapa.getStyleClass().add("texto-erro");
                    log.get().registrar(no, "Falha ao ler ciclos: " + ff, null, LogEventos.Tipo.ERRO);
                    item = new Label(quando + "   Válvula " + String.format("%02d", no) + "   leitura de ciclos FALHOU: " + ff);
                    item.getStyleClass().add("texto-erro");
                }
                item.setWrapText(true);
                historico.getChildren().addFirst(item);
            });
        });
    }

    /** Vê quais redes VALVULA_n estão no ar e pergunta se tira todas do modo setup. */
    private void procurarTodasParaSair() {
        if (ocupado) {
            return;
        }
        int total = valvula.getItems().size();
        sairSetupTodas.setDisable(true);
        etapa.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta");
        etapa.setText("Procurando válvulas em modo setup…");
        Thread.ofVirtual().start(() -> {
            java.util.List<Integer> achadas = new java.util.ArrayList<>();
            String falha = null;
            try {
                java.util.List<String> vis = wifi.redesVisiveis();
                for (int n = 1; n <= total; n++) {
                    if (vis.contains(AtualizadorValvula.ssid(n))) {
                        achadas.add(n);
                    }
                }
            } catch (IOException e) {
                falha = e.getMessage();
            }
            String ff = falha;
            Platform.runLater(() -> {
                atualizarBotoes();
                if (ff != null) {
                    etapa.setText("✗ Wi-Fi indisponível: " + ff);
                    etapa.getStyleClass().add("texto-erro");
                } else if (achadas.isEmpty()) {
                    etapa.setText("Nenhuma rede VALVULA_1 a VALVULA_" + total + " apareceu. Nenhuma válvula parece estar em modo setup perto do PC.");
                    etapa.getStyleClass().add("texto-alerta");
                } else {
                    etapa.setText("");
                    confirmarSairSetup(achadas);
                }
            });
        });
    }

    private void confirmarSairSetup(java.util.List<Integer> nos) {
        if (ocupado || nos.isEmpty()) {
            return;
        }
        String lista = nos.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
        String texto = (nos.size() == 1
                ? "Tirar a válvula " + lista + " do modo setup?\n\nO PC vai entrar na rede " + AtualizadorValvula.ssid(nos.getFirst())
                : "Tirar " + nos.size() + " válvulas do modo setup (" + lista + ")?\n\nO PC vai entrar na rede de cada uma, uma por vez,")
                + " e fazer o mesmo que \"Sair\" → \"SIM, INICIAR VÁLVULA\" na página da válvula. Ela volta ao modo "
                + "operação e reinicia; a rede VALVULA_n some.\n\nSe o motor estiver se movendo, a válvula recusa.";
        ButtonType sairBt = new ButtonType("Sair do modo setup", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelarBt = new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert confirma = new Alert(Alert.AlertType.CONFIRMATION, texto, sairBt, cancelarBt);
        confirma.setHeaderText(nos.size() == 1 ? "Sair do modo setup: válvula " + lista : "Sair do modo setup: " + nos.size() + " válvulas");
        confirma.initOwner(janela.get());
        Tema.aplicar(confirma);
        if (confirma.showAndWait().orElse(cancelarBt) != sairBt) {
            return;
        }
        sairSetupAgora(nos, senha.getText());
    }

    /** Tira as válvulas do modo setup, uma por vez, fora da thread da tela. */
    void sairSetupAgora(java.util.List<Integer> nos, String senhaRede) {
        if (!reservarWifi.getAsBoolean()) {
            return;
        }
        ocupado = true;
        atualizarBotoes();
        barra.setProgress(0);
        etapa.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta");
        Thread.ofVirtual().start(() -> {
            int ok = 0;
            try {
                for (int i = 0; i < nos.size(); i++) {
                    int no = nos.get(i);
                    int feitas = i;
                    AtualizadorValvula.Ouvinte ouvinte = new AtualizadorValvula.Ouvinte() {
                        @Override
                        public void etapa(String t) {
                            Platform.runLater(() -> etapa.setText((nos.size() > 1 ? "[" + (feitas + 1) + "/" + nos.size() + "] " : "") + t));
                        }

                        @Override
                        public void progresso(double f) {
                            Platform.runLater(() -> barra.setProgress((feitas + f) / nos.size()));
                        }
                    };
                    AtualizadorValvula.SaidaSetup r = null;
                    String falha = null;
                    try {
                        r = atualizador.sairDoSetup(no, senhaRede, ouvinte);
                    } catch (IOException e) {
                        falha = e.getMessage();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        falha = "Interrompido.";
                    }
                    if (r != null && r.aceito()) {
                        ok++;
                    }
                    AtualizadorValvula.SaidaSetup fr = r;
                    String ff = falha;
                    Platform.runLater(() -> registrarSaida(no, fr, ff));
                    if (falha != null && falha.contains("cancelad")) {
                        break;
                    }
                }
            } finally {
                liberarWifi.run();
            }
            int fOk = ok;
            Platform.runLater(() -> {
                ocupado = false;
                atualizarBotoes();
                mostrarRedeAtual();
                barra.setProgress(1);
                if (nos.size() > 1) {
                    etapa.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta");
                    etapa.setText((fOk == nos.size() ? "✓ " : "⚠ ") + fOk + " de " + nos.size()
                            + " válvulas saíram do modo setup. Veja o histórico abaixo.");
                    etapa.getStyleClass().add(fOk == nos.size() ? "texto-ok" : "texto-alerta");
                }
            });
        });
    }

    private void registrarSaida(int no, AtualizadorValvula.SaidaSetup r, String falha) {
        String texto;
        String estilo;
        LogEventos.Tipo tipo;
        if (r == null) {
            texto = "✗ Válvula " + no + ": não saiu do modo setup: " + falha;
            estilo = "texto-erro";
            tipo = LogEventos.Tipo.ERRO;
        } else if (!r.aceito()) {
            texto = "✗ Válvula " + no + " recusou sair do modo setup: o motor está se movendo. Espere parar e tente de novo.";
            estilo = "texto-erro";
            tipo = LogEventos.Tipo.ERRO;
        } else if (r.confirmado()) {
            texto = "✓ Válvula " + no + " saiu do modo setup e está reiniciando em modo operação.";
            estilo = "texto-ok";
            tipo = LogEventos.Tipo.OK;
        } else {
            texto = "⚠ Válvula " + no + ": comando enviado, mas a rede " + AtualizadorValvula.ssid(no)
                    + " não caiu em 20 s. Confira se ela saiu do modo setup.";
            estilo = "texto-alerta";
            tipo = LogEventos.Tipo.ALERTA;
        }
        etapa.setText(texto);
        etapa.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta");
        etapa.getStyleClass().add(estilo);
        log.get().registrar(no, texto.substring(2), null, tipo);
        historico.getChildren().remove(historicoVazio);
        Label item = new Label(HORA.format(LocalDateTime.now()) + "   Válvula " + String.format("%02d", no) + "   "
                + texto.substring(2).replaceFirst("^Válvula \\d+:? ?", ""));
        item.getStyleClass().add(estilo);
        item.setWrapText(true);
        historico.getChildren().addFirst(item);
    }

    /** Usado pela pré-visualização. */
    void lerCiclosAgora() {
        lerCiclos();
    }

    private void atualizarBotoes() {
        boolean pronto = arquivo != null && arquivo.valido() && valvula.getValue() != null;
        atualizar.setDisable(ocupado || !pronto);
        cancelar.setDisable(!ocupado);
        escolher.setDisable(ocupado);
        procurar.setDisable(ocupado);
        lerCiclos.setDisable(ocupado || valvula.getValue() == null);
        sairSetup.setDisable(ocupado || valvula.getValue() == null);
        sairSetupTodas.setDisable(ocupado);
        valvula.setDisable(ocupado);
        senha.setDisable(ocupado);
    }

    private static void status(Label l, String texto, boolean ok) {
        l.setText(texto);
        l.getStyleClass().removeAll("texto-ok", "texto-erro");
        l.getStyleClass().add(ok ? "texto-ok" : "texto-erro");
    }

    private static Label rotulo(String t) {
        Label l = new Label(t);
        l.getStyleClass().add("rotulo-campo");
        return l;
    }

    private static VBox passo(String numero, String titulo, javafx.scene.Node... corpo) {
        Label n = new Label(numero);
        n.getStyleClass().add("passo-numero");
        n.setMinWidth(Region.USE_PREF_SIZE);
        Label t = new Label(titulo);
        t.getStyleClass().add("painel-titulo");
        HBox cab = new HBox(10, n, t);
        cab.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(10);
        v.getChildren().add(cab);
        v.getChildren().addAll(corpo);
        v.getStyleClass().add("painel");
        return v;
    }

    private static final class CelulaValvula extends ListCell<Integer> {
        @Override
        protected void updateItem(Integer n, boolean vazio) {
            super.updateItem(n, vazio);
            setText(vazio || n == null ? null : String.format("Válvula %02d  (rede VALVULA_%d)", n, n));
        }
    }
}
