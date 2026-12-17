package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.CategoriaErro;
import br.com.wbm.controlar.core.CodigosErro;
import br.com.wbm.controlar.core.ComandoSetpoint;
import br.com.wbm.controlar.core.IdadeDado;
import br.com.wbm.controlar.core.LeituraValvula;
import br.com.wbm.controlar.core.NumeroSerie;
import br.com.wbm.controlar.core.ResultadoLeitura;
import br.com.wbm.controlar.core.Varredura;
import br.com.wbm.controlar.core.InfoValvulaWifi;
import br.com.wbm.controlar.core.VersoesFirmware;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Card de uma válvula na Visão Geral (ERS RF09 a RF11, RF13, RF26). Só deve ser mexido na thread do JavaFX.
 * Cor: verde sem erro, vermelho com problema, amarelo em manual local; em simulação, a cor do erro de base
 * com borda azul. Clicar no card seleciona a válvula no painel de controle.
 */
final class CardValvula extends VBox {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    static final int MAX_LEMBRETE = 120;
    private static final String[] ESTADOS = {"card-ok", "card-erro", "card-semcom", "card-simulacao",
            "card-manual", "card-semresposta", "card-aguardando", "card-sim-ok", "card-sim-erro", "card-naocadastrada"};

    private final int no;
    private final TextField serie = new TextField();
    private final Label status = new Label("Aguardando");
    private final Label ponto = new Label("●");
    private final Label setpoint = valor();
    private final Label posicao = valor();
    private final Label temperatura = valor();
    private final Label modo = new Label("--");
    private final Label erros = new Label("Aguardando leitura");
    private final Label idade = new Label("");
    private final Label rodape = new Label("");
    private final Label comando = new Label("");
    private final Label firmware = new Label("--");
    private final Label firmwareChip = new Label("antiga");
    private final Label ciclos = new Label("--");
    private final Label idMestre = new Label("--");
    private final Label sinal = new Label("não lido");
    private final Label sinalData = new Label("");
    private final Label ciclosData = new Label("");
    private final TextField lembrete = new TextField();
    private final Label chipLembrete = new Label("OBS");
    private Consumer<String> aoMudarLembrete = t -> { };
    private InfoValvulaWifi infoWifi;
    private VersoesFirmware versoesMestre;
    private IdadeDado idadeDado = new IdadeDado();
    private CategoriaErro ultimaCategoria;
    private LeituraValvula ultimaLeitura;

    CardValvula(int no, String serieInicial, Consumer<String> aoMudarSerie) {
        this(no, serieInicial, aoMudarSerie, null);
    }

    CardValvula(int no, String serieInicial, Consumer<String> aoMudarSerie, Consumer<CardValvula> aoSelecionar) {
        this.no = no;
        getStyleClass().addAll("card", "card-aguardando");
        setPadding(new Insets(12, 14, 10, 14));
        setSpacing(6);
        setPrefWidth(262);
        setMinWidth(262);
        setMaxWidth(262);

        Label titulo = new Label("Válvula %02d".formatted(no));
        titulo.getStyleClass().add("card-titulo");
        ponto.getStyleClass().addAll("ponto", "ponto-desligado");
        status.getStyleClass().addAll("card-status", "texto-desligado");
        HBox estadoBox = new HBox(4, ponto, status);
        estadoBox.setAlignment(Pos.CENTER_LEFT);
        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        serie.setPromptText("0000");
        serie.setPrefColumnCount(4);
        serie.setMaxWidth(58);
        serie.getStyleClass().add("card-serie");
        serie.setTextFormatter(new TextFormatter<String>(m -> NumeroSerie.parcialValido(m.getControlNewText()) ? m : null));
        serie.setText(serieInicial == null ? "" : serieInicial);
        serie.textProperty().addListener((o, a, n) -> {
            marcarSerieIncompleta();
            aoMudarSerie.accept(n);
        });
        marcarSerieIncompleta();
        titulo.setMinWidth(Region.USE_PREF_SIZE);
        chipLembrete.getStyleClass().addAll("chip", "chip-lembrete");
        chipLembrete.setMinWidth(Region.USE_PREF_SIZE);
        chipLembrete.setVisible(false);
        chipLembrete.setManaged(false);
        HBox topo = new HBox(8, titulo, chipLembrete, espaco, estadoBox);
        topo.setAlignment(Pos.CENTER_LEFT);
        HBox campoSerie = new HBox(serie);

        modo.getStyleClass().addAll("chip", "chip-nenhum");
        erros.getStyleClass().add("card-erro-texto");
        erros.setWrapText(true);
        erros.setMaxWidth(140);
        erros.setMinHeight(Region.USE_PREF_SIZE);

        GridPane grade = new GridPane();
        grade.setHgap(10);
        grade.setVgap(4);
        grade.addRow(0, rotulo("Setpoint"), setpoint);
        grade.addRow(1, rotulo("Posição atual"), posicao);
        grade.addRow(2, rotulo("Temperatura"), temperatura);
        grade.addRow(3, rotulo("Modo"), modo);
        grade.addRow(4, rotulo("Erros"), erros);
        grade.addRow(5, rotulo("Nº de série"), campoSerie);
        firmware.getStyleClass().addAll("card-firmware");
        firmwareChip.getStyleClass().addAll("chip", "chip-fw-antiga");
        firmwareChip.setVisible(false);
        firmwareChip.setManaged(false);
        firmwareChip.setMinWidth(Region.USE_PREF_SIZE);
        firmwareChip.setTooltip(new javafx.scene.control.Tooltip("Versão menor que a mais recente vista na rede"));
        firmware.setMinWidth(Region.USE_PREF_SIZE);
        HBox linhaFw = new HBox(6, firmware, firmwareChip);
        linhaFw.setAlignment(Pos.CENTER_LEFT);
        grade.addRow(6, rotulo("Firmware"), linhaFw);
        ciclos.getStyleClass().add("card-firmware");
        ciclos.setMinWidth(Region.USE_PREF_SIZE);
        ciclosData.getStyleClass().add("card-rodape");
        ciclos.setTooltip(new javafx.scene.control.Tooltip(
                "Ciclos contados pela própria válvula. Leia na tela Firmware com a válvula em modo setup."));
        HBox linhaCiclos = new HBox(6, ciclos, ciclosData);
        linhaCiclos.setAlignment(Pos.BASELINE_LEFT);
        grade.addRow(7, rotulo("Ciclos"), linhaCiclos);
        idMestre.getStyleClass().add("card-firmware");
        idMestre.setTooltip(new javafx.scene.control.Tooltip("ID desta válvula no dashboard do mestre"));
        grade.addRow(8, rotulo("ID (mestre)"), idMestre);
        sinal.getStyleClass().addAll("card-sinal", "texto-desligado");
        sinal.setWrapText(true);
        sinal.setMaxWidth(140);
        sinal.setMinHeight(Region.USE_PREF_SIZE);
        sinalData.getStyleClass().add("card-rodape");
        sinalData.setWrapText(true);
        sinalData.setMaxWidth(140);
        sinalData.setMinHeight(Region.USE_PREF_SIZE);
        sinal.setTooltip(new javafx.scene.control.Tooltip(
                "Qualidade da comunicação no dashboard do mestre. Use \"Atualizar sinal\" no topo dos cards."));
        grade.addRow(9, rotulo("Sinal"), new VBox(0, sinal, sinalData));
        javafx.scene.layout.ColumnConstraints c0 = new javafx.scene.layout.ColumnConstraints(96);
        grade.getColumnConstraints().add(c0);

        idade.getStyleClass().add("card-idade");
        rodape.getStyleClass().add("card-rodape");
        Region espacoRodape = new Region();
        HBox.setHgrow(espacoRodape, Priority.ALWAYS);
        HBox linhaRodape = new HBox(6, idade, espacoRodape, rodape);
        linhaRodape.setAlignment(Pos.CENTER_LEFT);

        // Observação do operador ("olhar vazamento"...): vale enquanto o mestre estiver conectado.
        lembrete.setPromptText("observação (ex.: olhar vazamento)");
        lembrete.getStyleClass().add("card-lembrete");
        lembrete.setTextFormatter(new TextFormatter<String>(m -> m.getControlNewText().length() <= MAX_LEMBRETE ? m : null));
        lembrete.textProperty().addListener((o, a, n) -> {
            marcarLembrete();
            aoMudarLembrete.accept(n.strip());
        });
        lembrete.setOnAction(e -> requestFocus());

        comando.getStyleClass().add("card-comando");
        comando.setWrapText(true);
        comando.setMaxWidth(234);
        comando.setMinHeight(Region.USE_PREF_SIZE);
        comando.setManaged(false);
        comando.setVisible(false);

        Label obs = new Label("OBS:");
        obs.getStyleClass().add("card-obs");
        obs.setMinWidth(Region.USE_PREF_SIZE);
        HBox.setHgrow(lembrete, Priority.ALWAYS);
        HBox linhaObs = new HBox(6, obs, lembrete);
        linhaObs.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(topo, grade, linhaObs, linhaRodape, comando);
        if (aoSelecionar != null) {
            setOnMouseClicked(e -> aoSelecionar.accept(this));
        }
    }

    // --- Card grande do modo exibição: só o principal, com letras grandes ---

    private VBox tile;

    /** Card do modo exibição, ligado a este card (mesmos valores e mesma cor). Tamanho da letra vem de {@link #ajustarTile}. */
    VBox tileExibicao() {
        if (tile != null) {
            return tile;
        }
        Label t = new Label(String.format("Válvula %02d", no));
        t.getStyleClass().add("tile-titulo");
        t.setMinWidth(Region.USE_PREF_SIZE);
        Label p = new Label("●");
        espelhar(ponto, p, "tile-ponto");
        Label st = new Label();
        st.textProperty().bind(status.textProperty());
        espelhar(status, st, "tile-status");
        p.setMinWidth(Region.USE_PREF_SIZE);
        st.setMinWidth(0); // em card estreito o status encolhe ("Não cadas…"), o nome da válvula não
        Region esp = new Region();
        HBox.setHgrow(esp, Priority.ALWAYS);
        HBox topo = new HBox(8, t, esp, p, st);
        topo.setAlignment(Pos.CENTER_LEFT);

        VBox valores = valorTile("Posição", posicao);
        Label sec = new Label();
        sec.textProperty().bind(javafx.beans.binding.Bindings.concat(
                "Setpoint ", setpoint.textProperty(), "   ·   ", temperatura.textProperty()));
        sec.getStyleClass().add("tile-secundario");

        Label er = new Label();
        er.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(
                () -> "Nenhum".equals(erros.getText()) ? "Sem erro" : erros.getText(), erros.textProperty()));
        er.getStyleClass().addAll("card-erro-texto", "tile-erro");
        er.setWrapText(true);
        er.setMinHeight(Region.USE_PREF_SIZE);

        Label ob = new Label();
        ob.textProperty().bind(javafx.beans.binding.Bindings.concat("OBS: ", lembrete.textProperty()));
        ob.getStyleClass().add("tile-obs");
        ob.setWrapText(true);
        ob.setMinHeight(Region.USE_PREF_SIZE);
        ob.visibleProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                () -> !lembrete.getText().isBlank(), lembrete.textProperty()));
        ob.managedProperty().bind(ob.visibleProperty());

        Region fim = new Region();
        VBox.setVgrow(fim, Priority.ALWAYS);
        tile = new VBox(10, topo, valores, sec, er, ob, fim);
        tile.setPadding(new Insets(14, 18, 14, 18));
        Runnable cor = () -> {
            java.util.List<String> c = new java.util.ArrayList<>(getStyleClass());
            c.remove("card-selecionado");
            c.add("tile");
            tile.getStyleClass().setAll(c);
        };
        getStyleClass().addListener((javafx.collections.ListChangeListener<String>) ch -> cor.run());
        cor.run();
        return tile;
    }

    /** Tamanho do card grande e da letra (em px; o resto do card usa em). */
    void ajustarTile(double largura, double altura, double fonte) {
        VBox v = tileExibicao();
        v.setMinSize(largura, altura);
        v.setPrefSize(largura, altura);
        v.setMaxSize(largura, altura);
        v.setStyle("-fx-font-size: " + Math.round(fonte) + "px;");
        v.setSpacing(Math.round(fonte * 0.45));
    }

    private static VBox valorTile(String rotulo, Label origem) {
        Label r = new Label(rotulo);
        r.getStyleClass().add("tile-rotulo");
        Label v = new Label();
        v.textProperty().bind(origem.textProperty());
        v.getStyleClass().add("tile-valor");
        v.setMinWidth(Region.USE_PREF_SIZE);
        return new VBox(0, r, v);
    }

    /** Copia as classes de cor (texto-ok, ponto-erro...) de um rótulo do card para o rótulo do card grande. */
    private static void espelhar(Label de, Label para, String extra) {
        Runnable r = () -> {
            java.util.List<String> c = new java.util.ArrayList<>(de.getStyleClass());
            c.add(extra);
            para.getStyleClass().setAll(c);
        };
        de.getStyleClass().addListener((javafx.collections.ListChangeListener<String>) ch -> r.run());
        r.run();
    }

    /** Trava o nº de série durante o ciclo: ele já está no relatório. */
    void definirSerieEditavel(boolean editavel) {
        serie.setEditable(editavel);
    }

    void definirSerie(String valor) {
        serie.setText(valor == null ? "" : valor);
    }

    /** Mostra o lembrete salvo, sem gravar de novo; depois, cada mudança vai para {@code aoMudar}. */
    void definirLembrete(String texto, Consumer<String> aoMudar) {
        aoMudarLembrete = t -> { };
        lembrete.setText(texto == null ? "" : texto);
        aoMudarLembrete = aoMudar == null ? t -> { } : aoMudar;
    }

    String lembrete() {
        return lembrete.getText().strip();
    }

    private void marcarLembrete() {
        boolean tem = !lembrete.getText().isBlank();
        chipLembrete.setVisible(tem);
        chipLembrete.setManaged(tem);
        chipLembrete.setTooltip(tem ? new javafx.scene.control.Tooltip(lembrete.getText().strip()) : null);
        lembrete.getStyleClass().remove("lembrete-ativo");
        if (tem) {
            lembrete.getStyleClass().add("lembrete-ativo");
        }
    }

    void marcarSelecionado(boolean selecionado) {
        getStyleClass().remove("card-selecionado");
        if (selecionado) {
            getStyleClass().add("card-selecionado");
        }
    }

    /** Mostra no card o resultado do último setpoint enviado. */
    void mostrarComando(int valor, Instant quando, boolean sucesso, String detalhe) {
        comando.getStyleClass().removeAll("comando-ok", "comando-falha", "comando-enviando");
        String hora = HORA.format(quando);
        if (sucesso) {
            comando.setText("Setpoint " + ComandoSetpoint.descrever(valor) + " enviado às " + hora);
            comando.getStyleClass().add("comando-ok");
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

    /** Volta o card ao estado inicial (ao desconectar do mestre). O nº de série fica; a OBS é apagada. */
    void limpar() {
        lembrete.clear();
        setpoint.setText("--");
        posicao.setText("--");
        temperatura.setText("--");
        definirModo("--", "chip-nenhum");
        erros.setText("Aguardando leitura");
        definirStatus("Aguardando", "desligado");
        rodape.setText("");
        idade.setText("");
        idadeDado = new IdadeDado();
        ultimaCategoria = null;
        ultimaLeitura = null;
        comando.setText("");
        comando.setManaged(false);
        comando.setVisible(false);
        mostrarFirmware(null);
        marcar("card-aguardando");
    }

    /**
     * Mostra a versão de firmware que o mestre informou para esta válvula.
     * Nulo = ainda não lido (ou desconectado).
     */
    void mostrarFirmware(VersoesFirmware versoes) {
        versoesMestre = versoes;
        firmwareChip.setVisible(false);
        firmwareChip.setManaged(false);
        boolean temDoMestre = versoes != null && versoes.suportado();
        if (!temDoMestre && infoWifi != null && !infoWifi.versao().isBlank()) {
            // O mestre não informa versões: mostra a que o app leu da própria válvula.
            firmware.setText(versaoDaValvula());
            return;
        }
        if (versoes == null) {
            firmware.setText("--");
            return;
        }
        if (!versoes.suportado()) {
            firmware.setText("mestre sem suporte");
            return;
        }
        VersoesFirmware.Valvula v = versoes.valvula(no).orElse(null);
        if (v == null || !v.conhecido()) {
            firmware.setText(infoWifi != null && !infoWifi.versao().isBlank() ? versaoDaValvula() : "sem informação");
            return;
        }
        firmware.setText(v.versaoTexto());
        boolean antiga = versoes.status(v) == VersoesFirmware.Status.DESATUALIZADA;
        firmwareChip.setVisible(antiga);
        firmwareChip.setManaged(antiga);
    }

    private String versaoDaValvula() {
        String v = infoWifi.versao();
        int build = v.indexOf(" (");
        firmware.setTooltip(new javafx.scene.control.Tooltip("Lida da própria válvula pelo Wi-Fi: " + v));
        return (build > 0 ? v.substring(0, build) : v) + " (da válvula)";
    }

    /** Sinal lido no dashboard do mestre (nulo = ainda não lido ou a válvula não apareceu lá). */
    void mostrarSinal(br.com.wbm.controlar.core.SinalValvula s) {
        sinal.getStyleClass().removeAll("texto-ok", "texto-alerta", "texto-erro", "texto-desligado");
        if (s == null) {
            idMestre.setText("--");
            sinal.setText("não lido");
            sinalData.setText("");
            sinal.getStyleClass().add("texto-desligado");
            return;
        }
        idMestre.setText(String.valueOf(s.id()));
        String resumo = s.resumo();
        int corte = resumo.indexOf(" · ");
        sinal.setText(corte > 0 ? resumo.substring(0, corte) : resumo);
        String hora = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                .format(s.lidoEm().atZone(java.time.ZoneId.systemDefault()));
        sinalData.setText((corte > 0 ? resumo.substring(corte + 3) + " · " : "") + hora);
        sinal.setTooltip(new javafx.scene.control.Tooltip(s.rede().isEmpty()
                ? "Qualidade da comunicação no dashboard do mestre."
                : "Qualidade da comunicação no dashboard do mestre. Rede: " + s.rede()
                  + (s.viaMesh() && s.rssi() == 0 ? " (RSSI/SNR só existem no LoRa)" : "")));
        sinal.getStyleClass().add(switch (s.nivel()) {
            case BOM -> "texto-ok";
            case MEDIO -> "texto-alerta";
            case RUIM -> "texto-erro";
            case SEM_DADO -> "texto-desligado";
        });
    }

    /** Ciclos que o app leu da própria válvula pelo Wi-Fi (nulo = nunca lido). */
    void mostrarCiclos(InfoValvulaWifi info) {
        infoWifi = info;
        if (info == null) {
            ciclos.setText("não lido");
            ciclosData.setText("");
        } else {
            ciclos.setText(String.format(java.util.Locale.forLanguageTag("pt-BR"), "%,d", info.ciclos()));
            ciclosData.setText("lido " + java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm")
                    .format(info.lidoEm().atZone(java.time.ZoneId.systemDefault())));
        }
        mostrarFirmware(versoesMestre);
    }

    /** Destaca as válvulas que estão no ciclo em andamento. */
    void marcarNoCiclo(boolean noCiclo) {
        getStyleClass().remove("card-no-ciclo");
        if (noCiclo) {
            getStyleClass().add("card-no-ciclo");
        }
    }

    int no() {
        return no;
    }

    /** Categoria da última leitura boa; nula antes da primeira leitura ou em falha do mestre. */
    CategoriaErro categoriaAtual() {
        return ultimaCategoria;
    }

    Optional<LeituraValvula> ultimaLeitura() {
        return Optional.ofNullable(ultimaLeitura);
    }

    /** A última leitura mostra que o mestre não tem esta válvula cadastrada. */
    boolean naoCadastrada() {
        return ultimaLeitura != null && ultimaLeitura.naoCadastrada();
    }

    /** "Online", "Offline" etc., para o painel de controle. */
    String textoStatus() {
        return status.getText();
    }

    void atualizar(Varredura v) {
        rodape.setText(HORA.format(v.horario()) + " · " + (v.sucesso() ? v.tempoRespostaMs() + " ms" : v.resultado().rotulo()));
        if (!v.sucesso()) {
            idade.setText(idadeDado.texto(v.horario()));
            ultimaCategoria = null;
            marcar("card-semresposta");
            definirStatus("Sem resposta", "alerta");
            erros.setText(textoFalha(v.resultado()));
            return;
        }
        LeituraValvula l = v.valvula(no).orElse(null);
        if (l == null) {
            return;
        }
        ultimaLeitura = l;
        if (l.naoCadastrada()) {
            // O mestre não escreve nada para esta válvula: os zeros não são leitura de verdade.
            ultimaCategoria = null;
            idadeDado = new IdadeDado();
            idade.setText("");
            setpoint.setText("--");
            posicao.setText("--");
            temperatura.setText("--");
            erros.setText("Não cadastrada no mestre");
            definirStatus("Não cadastrada", "desligado");
            definirModo("--", "chip-nenhum");
            marcar("card-naocadastrada");
            return;
        }
        idadeDado.registrar(l, v.horario());
        idade.setText(idadeDado.texto(v.horario()));
        setpoint.setText(l.emStandby() ? "standby" : l.setpoint() + " %");
        posicao.setText(l.posicao() + " %");
        temperatura.setText(l.temperatura() + " °C");
        ultimaCategoria = l.categoriaErro();
        erros.setText(l.erro() == 0 ? "Nenhum" : CodigosErro.descrever(l.erro()) + " (" + l.erro() + ")");
        int base = erroBase(l.erro());
        if (base == 7) {
            definirStatus("Offline", "erro");
        } else {
            definirStatus("Online", "ok");
        }
        switch (ultimaCategoria) {
            case MANUAL_LOCAL -> definirModo(l.erro() == 39 ? "Manual" : "Manual local", "chip-manual");
            case SIMULACAO -> definirModo("Simulação", "chip-sim");
            default -> definirModo("Automático", "chip-auto");
        }
        marcar(classe(l.erro()));
    }

    /** Erro da válvula sem o acréscimo de simulação (20) ou manual local (30). */
    static int erroBase(int erro) {
        return switch (CodigosErro.classificar(erro)) {
            case SIMULACAO -> erro - 20;
            case MANUAL_LOCAL -> erro == 39 ? 0 : erro - 30;
            default -> erro;
        };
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

    private void definirStatus(String texto, String tipo) {
        status.setText(texto);
        ponto.getStyleClass().removeAll("ponto-ok", "ponto-erro", "ponto-alerta", "ponto-desligado");
        ponto.getStyleClass().add("ponto-" + tipo);
        status.getStyleClass().removeAll("texto-ok", "texto-erro", "texto-alerta", "texto-desligado");
        status.getStyleClass().add("texto-" + tipo);
    }

    private void definirModo(String texto, String classe) {
        modo.setText(texto);
        modo.getStyleClass().removeAll("chip-auto", "chip-manual", "chip-sim", "chip-nenhum");
        modo.getStyleClass().add(classe);
    }

    private void marcarSerieIncompleta() {
        boolean incompleta = !serie.getText().isEmpty() && NumeroSerie.ler(serie.getText()).isEmpty();
        serie.getStyleClass().remove("serie-incompleta");
        if (incompleta) {
            serie.getStyleClass().add("serie-incompleta");
        }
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
