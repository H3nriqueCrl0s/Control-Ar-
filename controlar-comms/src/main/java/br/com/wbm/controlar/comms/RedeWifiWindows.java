package br.com.wbm.controlar.comms;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Wi-Fi do Windows pelo {@code netsh wlan}. Funciona com o Windows em português ou inglês. */
public final class RedeWifiWindows implements RedeWifi {
    private final java.util.Set<String> criados = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Pattern SSID_INTERFACE = Pattern.compile("(?m)^[ \\t]*SSID[ \\t]*:[ \\t]*(.*?)[ \\t\\r]*$");
    private static final Pattern SSID_REDE = Pattern.compile("(?m)^[ \\t]*SSID[ \\t]+\\d+[ \\t]*:[ \\t]*(.*?)[ \\t\\r]*$");

    @Override
    public Optional<String> redeAtual() throws IOException {
        return lerRedeAtual(netsh("wlan", "show", "interfaces"));
    }

    @Override
    public List<String> redesVisiveis() throws IOException {
        return lerRedes(netsh("wlan", "show", "networks"));
    }

    @Override
    public void conectar(String ssid, String senha, Duration limite) throws IOException, InterruptedException {
        Path perfil = Files.createTempFile("controlar-wifi", ".xml");
        try {
            Files.writeString(perfil, perfilXml(ssid, senha), StandardCharsets.UTF_8);
            netsh("wlan", "add", "profile", "filename=" + perfil, "user=current");
            criados.add(ssid);
        } catch (IOException e) {
            // Já existe um perfil com esse nome (criado pelo Windows quando alguém entrou na rede
            // pela barra de tarefas, ou para todos os usuários): usa esse perfil mesmo.
        } finally {
            Files.deleteIfExists(perfil);
        }
        netsh("wlan", "connect", "name=" + ssid, "ssid=" + ssid);
        Instant fim = Instant.now().plus(limite);
        while (Instant.now().isBefore(fim)) {
            if (redeAtual().filter(ssid::equals).isPresent()) {
                return;
            }
            Thread.sleep(700);
        }
        throw new IOException("O PC não conseguiu entrar na rede " + ssid + ".");
    }

    @Override
    public void voltarPara(Optional<String> ssid) throws IOException {
        if (ssid.isPresent()) {
            netsh("wlan", "connect", "name=" + ssid.get());
        } else {
            netsh("wlan", "disconnect");
        }
    }

    @Override
    public void esquecer(String ssid) {
        if (!criados.remove(ssid)) {
            return; // perfil que já existia antes: deixa como está
        }
        try {
            netsh("wlan", "delete", "profile", "name=" + ssid);
        } catch (IOException e) {
            // Perfil que sobra não atrapalha.
        }
    }

    static Optional<String> lerRedeAtual(String saida) {
        Matcher m = SSID_INTERFACE.matcher(saida);
        while (m.find()) {
            if (!m.group(1).isEmpty()) {
                return Optional.of(m.group(1));
            }
        }
        return Optional.empty();
    }

    static List<String> lerRedes(String saida) {
        LinkedHashSet<String> redes = new LinkedHashSet<>();
        Matcher m = SSID_REDE.matcher(saida);
        while (m.find()) {
            if (!m.group(1).isEmpty()) {
                redes.add(m.group(1));
            }
        }
        return new ArrayList<>(redes);
    }

    static String perfilXml(String ssid, String senha) {
        return """
                <?xml version="1.0"?>
                <WLANProfile xmlns="http://www.microsoft.com/networking/WLAN/profile/v1">
                  <name>%1$s</name>
                  <SSIDConfig><SSID><name>%1$s</name></SSID></SSIDConfig>
                  <connectionType>ESS</connectionType>
                  <connectionMode>manual</connectionMode>
                  <MSM><security>
                    <authEncryption><authentication>WPA2PSK</authentication><encryption>AES</encryption><useOneX>false</useOneX></authEncryption>
                    <sharedKey><keyType>passPhrase</keyType><protected>false</protected><keyMaterial>%2$s</keyMaterial></sharedKey>
                  </security></MSM>
                </WLANProfile>
                """.formatted(xml(ssid), xml(senha));
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String netsh(String... args) throws IOException {
        List<String> cmd = new ArrayList<>();
        cmd.add("netsh");
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String saida;
        try (InputStream in = p.getInputStream()) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            in.transferTo(buf);
            saida = decodificar(buf.toByteArray());
        }
        try {
            if (!p.waitFor(20, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("netsh não respondeu.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrompido.", e);
        }
        if (p.exitValue() != 0) {
            throw new IOException("netsh " + String.join(" ", args) + ": " + saida.strip());
        }
        return saida;
    }

    /** O netsh às vezes responde em UTF-8 e às vezes na página do console (850): tenta UTF-8 primeiro. */
    static String decodificar(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            try {
                return new String(bytes, Charset.forName("Cp850"));
            } catch (RuntimeException e2) {
                return new String(bytes, Charset.defaultCharset());
            }
        }
    }
}
