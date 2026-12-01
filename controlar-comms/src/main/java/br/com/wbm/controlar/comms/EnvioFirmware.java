package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.ArquivoFirmware;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Envia o .bin para a página de atualização da válvula em modo setup: o mesmo POST multipart que a
 * página {@code /serverIndex} faz (campo {@code update}, porta 8082). A válvula responde 200 "OK" e
 * reinicia, ou 400 com o motivo da recusa.
 */
public final class EnvioFirmware {
    public static final int PORTA = 8082;
    /** A válvula responde no IP do ponto de acesso (192.168.4.1); 192.168.4.2 é o que o firmware configura para a estação. */
    public static final List<String> ENDERECOS = List.of("192.168.4.1", "192.168.4.2");

    public record Resultado(boolean confirmado, String mensagem) {
    }

    private EnvioFirmware() {
    }

    /** Procura a página de atualização nos endereços dados; devolve a base (http://ip:porta) que respondeu. */
    public static Optional<URI> localizar(List<String> enderecos, int porta, Duration limite) {
        for (String ip : enderecos) {
            URI base = URI.create("http://" + ip + ":" + porta);
            try {
                HttpURLConnection c = (HttpURLConnection) base.resolve("/serverIndex").toURL().openConnection();
                c.setConnectTimeout((int) limite.toMillis());
                c.setReadTimeout((int) limite.toMillis());
                int codigo = c.getResponseCode();
                c.disconnect();
                if (codigo == 200) {
                    return Optional.of(base);
                }
            } catch (IOException e) {
                // tenta o próximo
            }
        }
        return Optional.empty();
    }

    public static Resultado enviar(URI base, ArquivoFirmware arquivo, DoubleConsumer progresso, BooleanSupplier cancelado)
            throws IOException {
        String fronteira = "----ControlAR" + UUID.randomUUID().toString().replace("-", "");
        byte[] inicio = ("--" + fronteira + "\r\n"
                + "Content-Disposition: form-data; name=\"update\"; filename=\"" + arquivo.nome() + "\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] fim = ("\r\n--" + fronteira + "--\r\n").getBytes(StandardCharsets.UTF_8);
        long total = inicio.length + arquivo.tamanho() + fim.length;

        HttpURLConnection c = (HttpURLConnection) base.resolve("/update").toURL().openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(5000);
        c.setReadTimeout(60000); // a gravação na flash termina antes da resposta
        c.setFixedLengthStreamingMode(total);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + fronteira);

        long enviados = 0;
        try (OutputStream out = c.getOutputStream(); InputStream in = Files.newInputStream(arquivo.caminho())) {
            out.write(inicio);
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelado.getAsBoolean()) {
                    c.disconnect();
                    throw new IOException("Envio cancelado. A válvula descarta o que recebeu e continua com o firmware antigo.");
                }
                out.write(buf, 0, n);
                enviados += n;
                progresso.accept((double) enviados / arquivo.tamanho());
            }
            out.write(fim);
        }
        progresso.accept(1.0);

        try {
            int codigo = c.getResponseCode();
            String corpo = ler(codigo >= 400 ? c.getErrorStream() : c.getInputStream());
            if (codigo == 200) {
                return new Resultado(true, "A válvula gravou o firmware e está reiniciando.");
            }
            throw new IOException("A válvula recusou: " + (corpo.isBlank() ? "HTTP " + codigo : corpo));
        } catch (java.net.SocketTimeoutException | java.net.SocketException e) {
            // A válvula reinicia logo depois de gravar; às vezes a resposta não chega.
            return new Resultado(false, "Arquivo enviado, mas a válvula não confirmou. Ela pode já estar reiniciando.");
        } finally {
            c.disconnect();
        }
    }

    private static String ler(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (in) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }
}
