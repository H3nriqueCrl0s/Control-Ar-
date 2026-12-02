package br.com.wbm.controlar.app;

import br.com.wbm.controlar.core.VersoesFirmware;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Página "Firmware": versão do mestre e de cada válvula, com o resumo de atualizadas, desatualizadas e
 * sem informação. Os dados vêm dos registradores 30300 a 30370 do mestre, lidos a cada minuto.
 * Só deve ser mexido na thread do JavaFX.
 */
final class PainelFirmware extends VBox {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    /** Uma linha da tabela. */
    record Linha(String dispositivo, String versao, VersoesFirmware.Status status, String ultimoAnuncio) {
    }

    private final Label versaoMestre = new Label("-");
    private final Label maisRecente = new Label("-");
    private final Label lidoEm = new Label("-");
    private final Label atualizadas = numero();
    private final Label desatualizadas = numero();
    private final Label semInfo = numero();
    private final Label aviso = new Label();
    final TableView<Linha> tabela = new TableView<>();
    private int quantidade = 20;
    private VersoesFirmware ultimas;

    PainelFirmware() {
        setSpacing(12);

        javafx.scene.layout.GridPane info = new javafx.scene.layout.GridPane();
        info.setHgap(12);
        info.setVgap(3);
        int li = 0;
        for (Object[] par : new Object[][]{{"Versão do mestre", versaoMestre},
                {"Versão mais recente na rede", maisRecente}, {"Lido às", lidoEm}}) {
            Label nome = new Label((String) par[0]);
            nome.getStyleClass().add("info-nome");
            ((Label) par[1]).getStyleClass().add("info-valor");
            info.addRow(li++, nome, (Label) par[1]);
        }

        atualizadas.getStyleClass().add("fw-ok");
        desatualizadas.getStyleClass().add("fw-antiga");
        semInfo.getStyleClass().add("fw-sem");
        HBox resumo = new HBox(28, bloco(atualizadas, "atualizadas"), bloco(desatualizadas, "desatualizadas"),
                bloco(semInfo, "sem informação"));
        resumo.setAlignment(Pos.CENTER_LEFT);
        Region espaco = new Region();
        HBox.setHgrow(espaco, Priority.ALWAYS);
        HBox topo = new HBox(16, info, espaco, resumo);
        topo.setAlignment(Pos.CENTER_LEFT);

        aviso.getStyleClass().add("fw-aviso");
        aviso.setWrapText(true);
        aviso.setMaxWidth(Double.MAX_VALUE);
        aviso.managedProperty().bind(aviso.visibleProperty());

        TableColumn<Linha, String> colDisp = new TableColumn<>("Dispositivo");
        colDisp.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().dispositivo()));
        colDisp.setPrefWidth(160);
        TableColumn<Linha, String> colVer = new TableColumn<>("Versão FW");
        colVer.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().versao()));
        colVer.setPrefWidth(150);
        TableColumn<Linha, VersoesFirmware.Status> colStatus = new TableColumn<>("Situação");
        colStatus.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().status()));
        colStatus.setPrefWidth(160);
        colStatus.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(VersoesFirmware.Status s, boolean vazio) {
                super.updateItem(s, vazio);
                getStyleClass().removeAll("fw-ok", "fw-antiga", "fw-sem");
                if (vazio || s == null) {
                    setText(null);
                    return;
                }
                setText(s.rotulo());
                getStyleClass().add(switch (s) {
                    case ATUALIZADA -> "fw-ok";
                    case DESATUALIZADA -> "fw-antiga";
                    case SEM_INFORMACAO -> "fw-sem";
                });
            }
        });
        TableColumn<Linha, String> colAnuncio = new TableColumn<>("Último anúncio");
        colAnuncio.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().ultimoAnuncio()));
        colAnuncio.setPrefWidth(170);
        tabela.getColumns().setAll(List.of(colDisp, colVer, colStatus, colAnuncio));
        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        tabela.setPlaceholder(new Label("Conecte ao mestre para ver as versões."));
        VBox.setVgrow(tabela, Priority.ALWAYS);

        Label nota = new Label("O mestre recebe a versão de cada válvula pelo LoRa. Uma válvula fica "
                + "\"desatualizada\" quando o build dela é menor que o mais recente visto na rede. "
                + "As versões são lidas logo ao conectar e depois a cada minuto.");
        nota.getStyleClass().add("info-nome");
        nota.setWrapText(true);

        getChildren().addAll(topo, aviso, tabela, nota);
        setPadding(new Insets(0));
        mostrar(null);
    }

    void definirQuantidade(int n) {
        quantidade = n;
        mostrar(ultimas);
    }

    /** Versão lida da página do mestre pelo Wi-Fi: vale quando o Modbus não informa a versão. */
    void mostrarVersaoWeb(String versaoWeb) {
        boolean modbusSemVersao = ultimas == null || !ultimas.suportado() || ultimas.versaoMestre() <= 0;
        if (versaoWeb != null && modbusSemVersao) {
            versaoMestre.setText(versaoWeb + " (pelo Wi-Fi)");
        }
    }

    /** Nulo = desconectado / ainda não lido. */
    void mostrar(VersoesFirmware v) {
        ultimas = v;
        aviso.setVisible(false);
        if (v == null) {
            versaoMestre.setText("-");
            maisRecente.setText("-");
            lidoEm.setText("-");
            atualizadas.setText("-");
            desatualizadas.setText("-");
            semInfo.setText("-");
            tabela.getItems().clear();
            return;
        }
        lidoEm.setText(HORA.format(v.horario()));
        if (!v.suportado()) {
            versaoMestre.setText("desconhecida");
            maisRecente.setText("-");
            atualizadas.setText("-");
            desatualizadas.setText("-");
            semInfo.setText("-");
            tabela.getItems().clear();
            aviso.setText("O firmware deste mestre ainda não informa as versões pelo Modbus (registradores "
                    + "30300 a 30370). Grave no mestre o firmware com essa função para ver as versões aqui.");
            aviso.setVisible(true);
            return;
        }
        versaoMestre.setText(v.versaoMestreTexto());
        maisRecente.setText(VersoesFirmware.formatarBuild(v.buildMaisRecente()));
        atualizadas.setText(String.valueOf(v.contar(VersoesFirmware.Status.ATUALIZADA, quantidade)));
        desatualizadas.setText(String.valueOf(v.contar(VersoesFirmware.Status.DESATUALIZADA, quantidade)));
        semInfo.setText(String.valueOf(v.contar(VersoesFirmware.Status.SEM_INFORMACAO, quantidade)));
        List<Linha> linhas = new ArrayList<>();
        for (VersoesFirmware.Valvula val : v.valvulas()) {
            if (val.no() > quantidade) {
                continue;
            }
            String anuncio = val.minutos().map(PainelFirmware::textoMinutos).orElse("nunca");
            linhas.add(new Linha("Válvula %02d".formatted(val.no()),
                    val.conhecido() ? val.versaoTexto() : "--", v.status(val), anuncio));
        }
        tabela.setItems(FXCollections.observableList(linhas));
    }

    static String textoMinutos(int m) {
        if (m < 1) {
            return "há menos de 1 min";
        }
        if (m < 60) {
            return "há " + m + " min";
        }
        return "há " + (m / 60) + " h " + (m % 60) + " min";
    }

    private static Label numero() {
        Label l = new Label("-");
        l.getStyleClass().add("fw-resumo-numero");
        return l;
    }

    private static VBox bloco(Label numero, String rotulo) {
        Label r = new Label(rotulo);
        r.getStyleClass().add("fw-resumo-rotulo");
        VBox b = new VBox(0, numero, r);
        b.setAlignment(Pos.CENTER);
        return b;
    }
}
