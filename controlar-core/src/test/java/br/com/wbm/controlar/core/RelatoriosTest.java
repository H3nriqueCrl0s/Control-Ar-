package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RelatoriosTest {
    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    private static final Instant T0 = Instant.parse("2026-12-01T17:30:05Z"); // 14:30:05 em Sao Paulo
    private static final RelatorioTxt.Contexto CTX =
            new RelatorioTxt.Contexto("1.0.0", 101, "COM4 19200 8N1, ID 101, funcao 03, timeout 1000 ms, 3 tentativas", "rev2_4-preliminar", SP);

    private static ConfiguracaoCiclo config(Path pasta, Duration duracao) {
        return new ConfiguracaoCiclo("Fulano da Silva",
                Map.of(3, new NumeroSerie("0042"), 5, new NumeroSerie("1203")), Optional.ofNullable(duracao), pasta);
    }

    private static Varredura ok(int segundos, int pos3, int erro3) {
        return Varredura.ok(T0.plusSeconds(segundos), 42, List.of(
                new LeituraValvula(3, 50, pos3, erro3, 31),
                new LeituraValvula(5, 150, 0, 0, -2)));
    }

    private static Varredura timeout(int segundos) {
        return Varredura.falha(T0.plusSeconds(segundos), 1003, new FalhaComunicacao(ResultadoLeitura.TIMEOUT, "x"));
    }

    private static VersoesFirmware firmware(int aammV3, int ddrrV3) {
        int[] b = new int[VersoesFirmware.QUANTIDADE_REGISTRADORES];
        b[0] = 31;
        b[1] = 2611;
        b[2] = 2903;
        b[13] = aammV3;
        b[33] = ddrrV3;
        return VersoesFirmware.decodificar(T0, b);
    }

    @Test
    void relatorioMostraFirmwareEMudancaNoCiclo() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), null), T0);
        assertTrue(RelatorioTxt.gerar(c, 3, CTX).contains("Firmware valvula   : nao lido\n"));
        c.registrarFirmware(firmware(2610, 1501));
        c.registrar(ok(2, 49, 0));
        String antes = RelatorioTxt.gerar(c, 3, CTX);
        assertTrue(antes.contains("Firmware mestre    : V3.1\n"), antes);
        assertTrue(antes.contains("Firmware valvula   : 26.10.15.01 (DESATUALIZADA, mais recente 26.11.29.03)\n"), antes);
        assertTrue(antes.contains("Firmware valvula   : sem informacao\n") == false);
        c.registrarFirmware(firmware(2611, 2903));
        c.finalizar(T0.plusSeconds(30), RegistroCiclo.MotivoFim.ENCERRADO_PELO_OPERADOR);
        c.registrarFirmware(VersoesFirmware.naoSuportado(T0)); // depois do fim: ignorada
        String t = RelatorioTxt.gerar(c, 3, CTX);
        assertTrue(t.contains("Firmware valvula   : 26.10.15.01 -> 26.11.29.03 (ATUALIZADA)\n"), t);
        assertTrue(RelatorioTxt.gerar(c, 5, CTX).contains("Firmware valvula   : sem informacao\n"));
    }

    @Test
    void relatorioMarcaLeituraDeValvulaNaoCadastrada() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), null), T0);
        c.registrar(Varredura.ok(T0.plusSeconds(2), 40, List.of(new LeituraValvula(5, 0, 0, 0, 0))));
        String t = RelatorioTxt.gerar(c, 5, CTX);
        assertTrue(t.contains("NAO CADASTRADA NO MESTRE"), t);
    }

    @Test
    void relatorioComMestreSemSuporte() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), null), T0);
        c.registrarFirmware(VersoesFirmware.naoSuportado(T0));
        String t = RelatorioTxt.gerar(c, 3, CTX);
        assertTrue(t.contains("Firmware mestre    : nao informado pelo mestre\n"), t);
    }

    @Test
    void relatorioCompletoComZerosLeituraEFalha() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), Duration.ofSeconds(30)), T0);
        c.registrar(ok(2, 49, 0));
        c.registrar(timeout(12));
        c.registrar(ok(22, 50, 3));
        c.finalizar(T0.plusSeconds(30), RegistroCiclo.MotivoFim.DURACAO_ATINGIDA);
        c.registrar(ok(40, 99, 0)); // depois do fim: ignorada

        String t = RelatorioTxt.gerar(c, 3, CTX);
        assertTrue(t.contains("N de serie         : 0042\n"), t);
        assertTrue(t.contains("Operador           : Fulano da Silva\n"));
        assertTrue(t.contains("Inicio / fim       : 01/12/2026 14:30:05 / 01/12/2026 14:30:35\n"), t);
        assertTrue(t.contains("Situacao           : COMPLETO\n"));
        assertTrue(t.contains("Duracao planejada  : 30 s\n"), t);
        assertTrue(t.contains("01/12/2026 14:30:07       50      49    0      31       42 OK\n"), t);
        assertTrue(t.contains("01/12/2026 14:30:17        -       -    -       -        - TIMEOUT\n"), t);
        assertTrue(t.contains("Leituras ok / total: 2 / 3\n"));
        assertTrue(t.contains("Posicao min / max  : 49 / 50\n"));
        assertTrue(t.contains("Erros observados   : 3 Erro 3 da válvula\n"));
        assertFalse(t.contains("99"));
        assertFalse(t.contains("\r"));

        String t5 = RelatorioTxt.gerar(c, 5, CTX);
        assertTrue(t5.contains(" STANDBY "), t5);
        assertTrue(t5.contains("Temp min / max     : -2 / -2\n"));
    }

    @Test
    void incompletoQuandoOperadorEncerraAntesOuSemLeitura() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), Duration.ofMinutes(60)), T0);
        c.registrar(timeout(2));
        c.finalizar(T0.plusSeconds(10), RegistroCiclo.MotivoFim.ENCERRADO_PELO_OPERADOR);
        String t = RelatorioTxt.gerar(c, 3, CTX);
        assertTrue(t.contains("Situacao           : INCOMPLETO (encerrado pelo operador antes da duração planejada; nenhuma leitura válida da válvula)"), t);
        assertTrue(t.contains("Posicao min / max  : -\n"));
    }

    @Test
    void semDuracaoEncerradoPeloOperadorECompleto() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), null), T0);
        c.registrar(ok(2, 50, 0));
        c.finalizar(T0.plusSeconds(10), RegistroCiclo.MotivoFim.ENCERRADO_PELO_OPERADOR);
        assertEquals(List.of(), c.pendencias(3));
        assertFalse(c.duracaoAtingida(T0.plusSeconds(999_999)));
    }

    @Test
    void duracaoAtingida() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), Duration.ofSeconds(30)), T0);
        assertFalse(c.duracaoAtingida(T0.plusSeconds(29)));
        assertTrue(c.duracaoAtingida(T0.plusSeconds(30)));
    }

    @Test
    void gravaUmArquivoPorValvulaSemSobrescrever(@TempDir Path pasta) throws Exception {
        RegistroCiclo c = new RegistroCiclo(config(pasta.resolve("relatorios"), Duration.ofSeconds(30)), T0);
        c.registrar(ok(2, 50, 0));
        c.finalizar(T0.plusSeconds(30), RegistroCiclo.MotivoFim.DURACAO_ATINGIDA);
        List<Path> primeiros = GeradorRelatorios.gravar(c, CTX);
        assertEquals(List.of("NS0042_20261201_143005.txt", "NS1203_20261201_143005.txt"),
                primeiros.stream().map(p -> p.getFileName().toString()).toList());
        List<Path> segundos = GeradorRelatorios.gravar(c, CTX);
        assertEquals("NS0042_20261201_143005_2.txt", segundos.get(0).getFileName().toString());
        String lido = Files.readString(primeiros.get(0), StandardCharsets.UTF_8);
        assertTrue(lido.contains("0042"));
        assertTrue(lido.contains("válvula") || lido.contains("nenhum"));
    }

    @Test
    void validaConfiguracaoDoCiclo() {
        Path p = Path.of(".");
        assertThrows(IllegalArgumentException.class, () -> new ConfiguracaoCiclo(" ", Map.of(1, new NumeroSerie("0001")), Optional.empty(), p));
        assertThrows(IllegalArgumentException.class, () -> new ConfiguracaoCiclo("Ana", Map.of(), Optional.empty(), p));
        assertThrows(IllegalArgumentException.class, () -> new ConfiguracaoCiclo("Ana",
                Map.of(1, new NumeroSerie("0001"), 2, new NumeroSerie("0001")), Optional.empty(), p));
        assertThrows(IllegalArgumentException.class, () -> new ConfiguracaoCiclo("Ana", Map.of(1, new NumeroSerie("0001")), Optional.of(Duration.ZERO), p));
    }

    @Test
    void relatorioListaSetpointsEnviados() {
        RegistroCiclo c = new RegistroCiclo(config(Path.of("."), Duration.ofSeconds(30)), T0);
        c.registrar(ok(2, 49, 0));
        c.registrarComando(new RegistroCiclo.Comando(T0.plusSeconds(5), 3, 80, true, ""));
        c.registrarComando(new RegistroCiclo.Comando(T0.plusSeconds(8), 3, 150, false, "Timeout"));
        c.registrarComando(new RegistroCiclo.Comando(T0.plusSeconds(9), 5, 20, true, ""));
        c.finalizar(T0.plusSeconds(30), RegistroCiclo.MotivoFim.DURACAO_ATINGIDA);

        String t = RelatorioTxt.gerar(c, 3, CTX);
        assertTrue(t.contains("Setpoints enviados : 2\n"), t);
        assertTrue(t.contains("SETPOINTS ENVIADOS PELO APP (operador Fulano da Silva)\n"), t);
        assertTrue(t.contains("01/12/2026 14:30:10  80 %                   OK (mestre recebeu)\n"), t);
        assertTrue(t.contains("01/12/2026 14:30:13  150 (standby)          FALHOU: Timeout\n"), t);
        assertTrue(RelatorioTxt.gerar(c, 5, CTX).contains("Setpoints enviados : 1\n"));
    }
}
