package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ArquivoFirmware;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class AtualizadorValvulaTest {

    static class WifiFalso implements RedeWifi {
        String atual = "Fabrica";
        List<String> visiveis = new ArrayList<>(List.of("Fabrica", "VALVULA_3"));
        List<String> acoes = new ArrayList<>();

        public Optional<String> redeAtual() { return Optional.ofNullable(atual); }
        public List<String> redesVisiveis() { return visiveis; }
        public void conectar(String ssid, String senha, Duration limite) { acoes.add("conectar " + ssid + " " + senha); atual = ssid; }
        public void voltarPara(Optional<String> ssid) { acoes.add("voltar " + ssid.orElse("-")); atual = ssid.orElse(null); }
        public void esquecer(String ssid) { acoes.add("esquecer " + ssid); }
    }

    static class EnvioFalso implements AtualizadorValvula.Envio {
        boolean pagina = true;
        IOException falha;
        public Optional<br.com.wbm.controlar.core.InfoValvulaWifi> lerInfo(int valvula, Duration limite) {
            return Optional.of(new br.com.wbm.controlar.core.InfoValvulaWifi(valvula, 4321, "V4.3", java.time.Instant.now()));
        }
        public Optional<URI> localizar(Duration limite) { return pagina ? Optional.of(URI.create("http://x")) : Optional.empty(); }
        public EnvioFirmware.Resultado enviar(URI base, ArquivoFirmware a, AtualizadorValvula.Ouvinte o, AtomicBoolean c) throws IOException {
            if (falha != null) throw falha;
            o.progresso(1.0);
            return new EnvioFirmware.Resultado(true, "ok");
        }
    }

    static final AtualizadorValvula.Ouvinte MUDO = new AtualizadorValvula.Ouvinte() {
        public void etapa(String t) { }
        public void progresso(double f) { }
    };

    ArquivoFirmware arquivo(Path dir) throws IOException {
        Path f = dir.resolve("valvula_v4_3.bin");
        Files.write(f, new byte[]{(byte) 0xE9, 1});
        return ArquivoFirmware.ler(f);
    }

    @Test
    void atualizaEVoltaParaARedeDeAntes(@TempDir Path dir) throws Exception {
        WifiFalso w = new WifiFalso();
        var r = new AtualizadorValvula(w, new EnvioFalso(), Duration.ofSeconds(2)).atualizar(3, arquivo(dir), "senha", MUDO);
        assertTrue(r.confirmado());
        assertEquals(List.of("conectar VALVULA_3 senha", "voltar Fabrica", "esquecer VALVULA_3"), w.acoes);
        assertEquals("Fabrica", w.atual);
    }

    @Test
    void voltaParaARedeMesmoQuandoOEnvioFalha(@TempDir Path dir) throws Exception {
        WifiFalso w = new WifiFalso();
        EnvioFalso e = new EnvioFalso();
        e.falha = new IOException("A válvula recusou: x");
        var a = new AtualizadorValvula(w, e, Duration.ofSeconds(2));
        assertThrows(IOException.class, () -> a.atualizar(3, arquivo(dir), "s", MUDO));
        assertEquals("Fabrica", w.atual);
    }

    @Test
    void avisaQuandoARedeNaoAparece(@TempDir Path dir) throws Exception {
        WifiFalso w = new WifiFalso();
        var a = new AtualizadorValvula(w, new EnvioFalso(), Duration.ofMillis(100));
        IOException ex = assertThrows(IOException.class, () -> a.atualizar(7, arquivo(dir), "s", MUDO));
        assertTrue(ex.getMessage().contains("VALVULA_7"));
        assertTrue(w.acoes.isEmpty(), "não deve mexer no Wi-Fi");
    }

    @Test
    void avisaQuandoAPaginaNaoResponde(@TempDir Path dir) throws Exception {
        WifiFalso w = new WifiFalso();
        EnvioFalso e = new EnvioFalso();
        e.pagina = false;
        var a = new AtualizadorValvula(w, e, Duration.ofMillis(200));
        IOException ex = assertThrows(IOException.class, () -> a.atualizar(3, arquivo(dir), "s", MUDO));
        assertTrue(ex.getMessage().contains("página"));
        assertEquals("Fabrica", w.atual);
    }

    @Test
    void avisaQuandoOPcNaoRecebeIp(@TempDir Path dir) throws Exception {
        WifiFalso w = new WifiFalso();
        EnvioFalso e = new EnvioFalso() {
            @Override
            public Optional<String> ipDoPc() { return Optional.empty(); }
        };
        var a = new AtualizadorValvula(w, e, Duration.ofMillis(200));
        IOException ex = assertThrows(IOException.class, () -> a.atualizar(3, arquivo(dir), "s", MUDO));
        assertTrue(ex.getMessage().contains("não recebeu IP"));
        assertEquals("Fabrica", w.atual);
    }

    @Test
    void sairDoSetupEVoltaParaARede() throws Exception {
        WifiFalso w = new WifiFalso();
        EnvioFalso e = new EnvioFalso() {
            @Override
            public SaidaSetupValvula.Resultado sairDoSetup(Duration limite) {
                return SaidaSetupValvula.Resultado.REINICIANDO;
            }
        };
        var r = new AtualizadorValvula(w, e, Duration.ofSeconds(1)).sairDoSetup(3, "s", MUDO);
        assertTrue(r.aceito());
        assertTrue(r.confirmado());
        assertEquals(List.of("conectar VALVULA_3 s", "voltar Fabrica", "esquecer VALVULA_3"), w.acoes);
    }

    @Test
    void sairDoSetupSemTextoConfirmaQuandoOPcCaiDaRede() throws Exception {
        WifiFalso w = new WifiFalso();
        EnvioFalso e = new EnvioFalso() {
            @Override
            public SaidaSetupValvula.Resultado sairDoSetup(Duration limite) {
                w.atual = null; // a válvula reiniciou e o Windows saiu da rede dela
                return SaidaSetupValvula.Resultado.CONEXAO_CAIU;
            }
        };
        var r = new AtualizadorValvula(w, e, Duration.ofSeconds(1)).sairDoSetup(3, "s", MUDO);
        assertTrue(r.confirmado());
    }

    @Test
    void sairDoSetupComMotorSeMovendoNaoConfirma() throws Exception {
        EnvioFalso e = new EnvioFalso() {
            @Override
            public SaidaSetupValvula.Resultado sairDoSetup(Duration limite) {
                return SaidaSetupValvula.Resultado.MOTOR_EM_MOVIMENTO;
            }
        };
        var r = new AtualizadorValvula(new WifiFalso(), e, Duration.ofSeconds(1)).sairDoSetup(3, "s", MUDO);
        assertFalse(r.aceito());
    }

    @Test
    void leCiclosEVoltaParaARede() throws Exception {
        WifiFalso w = new WifiFalso();
        var info = new AtualizadorValvula(w, new EnvioFalso(), Duration.ofSeconds(1)).lerInfo(3, "s", MUDO);
        assertEquals(4321, info.ciclos());
        assertEquals("Fabrica", w.atual);
        assertEquals(List.of("conectar VALVULA_3 s", "voltar Fabrica", "esquecer VALVULA_3"), w.acoes);
    }

    @Test
    void leSinalNaRedeDoMestreEVolta() throws Exception {
        WifiFalso w = new WifiFalso();
        w.visiveis.add("ControlAr_M101");
        EnvioFalso e = new EnvioFalso() {
            @Override
            public java.util.List<br.com.wbm.controlar.core.SinalValvula> lerSinal(Duration limite) {
                return br.com.wbm.controlar.core.SinalValvula.lerJson("[{\"id\":2,\"qTxtGeral\":\"BOA\"}]", java.time.Instant.now());
            }
        };
        var l = new AtualizadorValvula(w, e, Duration.ofSeconds(1)).lerSinal(101, "s", MUDO);
        assertEquals(1, l.size());
        assertEquals(List.of("conectar ControlAr_M101 s", "voltar Fabrica", "esquecer ControlAr_M101"), w.acoes);
    }

    @Test
    void avisaQuandoARedeDoMestreNaoAparece() {
        var a = new AtualizadorValvula(new WifiFalso(), new EnvioFalso(), Duration.ofMillis(100));
        IOException ex = assertThrows(IOException.class, () -> a.lerSinal(101, "s", MUDO));
        assertTrue(ex.getMessage().contains("ControlAr_M101"));
    }

    @Test
    void leSinalNaRedeDoModoSetupQuandoSoElaAparece() throws Exception {
        var w = new WifiFalso();
        w.visiveis.add("CONTROLADOR_120");
        EnvioFalso e = new EnvioFalso() {
            @Override
            public java.util.List<br.com.wbm.controlar.core.SinalValvula> lerSinalSetup(Duration limite) {
                return br.com.wbm.controlar.core.SinalValvula.lerJson("[{\"id\":5,\"qTxtGeral\":\"RUIM\"}]", java.time.Instant.now());
            }
        };
        var l = new AtualizadorValvula(w, e, Duration.ofSeconds(1)).lerSinal(120, "s", MUDO);
        assertEquals(5, l.getFirst().id());
        assertEquals(List.of("conectar CONTROLADOR_120 s", "voltar Fabrica", "esquecer CONTROLADOR_120"), w.acoes);
    }

    @Test
    void preferePaginaDoModoNormal() throws Exception {
        var w = new WifiFalso();
        w.visiveis.add("CONTROLADOR_120");
        w.visiveis.add("ControlAr_M120");
        new AtualizadorValvula(w, new EnvioFalso() {
            @Override
            public java.util.List<br.com.wbm.controlar.core.SinalValvula> lerSinal(Duration limite) {
                return List.of();
            }
        }, Duration.ofSeconds(1)).lerSinal(120, "s", MUDO);
        assertEquals("conectar ControlAr_M120 s", w.acoes.getFirst());
    }

    @Test
    void mandaValvulasParaSetupPelaRedeDeSetupDoMestre() throws Exception {
        var w = new WifiFalso();
        w.visiveis.add("CONTROLADOR_120");
        List<Boolean> comandos = new ArrayList<>();
        var e = new EnvioFalso() {
            @Override
            public Optional<Boolean> comandarSetup(boolean ativar, Duration limite) {
                comandos.add(ativar);
                return Optional.of(ativar);
            }
        };
        var r = new AtualizadorValvula(w, e, Duration.ofSeconds(1)).comandarSetupValvulas(120, true, "s", MUDO);
        assertEquals(Optional.of(true), r);
        assertEquals(List.of(true), comandos);
        assertEquals(List.of("conectar CONTROLADOR_120 s", "voltar Fabrica", "esquecer CONTROLADOR_120"), w.acoes);
    }

    @Test
    void comandoDeSetupAvisaQuandoMestreEstaNoModoNormal() {
        var w = new WifiFalso();
        w.visiveis.add("ControlAr_M120");
        var a = new AtualizadorValvula(w, new EnvioFalso(), Duration.ofMillis(100));
        IOException ex = assertThrows(IOException.class, () -> a.comandarSetupValvulas(120, true, "s", MUDO));
        assertTrue(ex.getMessage().contains("modo normal"), ex.getMessage());
    }

    @Test
    void naoEnviaArquivoInvalido(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("firmware.bin");
        Files.write(f, new byte[]{(byte) 0xE9});
        var a = new AtualizadorValvula(new WifiFalso(), new EnvioFalso(), Duration.ofSeconds(1));
        assertThrows(IOException.class, () -> a.atualizar(3, ArquivoFirmware.ler(f), "s", MUDO));
    }
}
