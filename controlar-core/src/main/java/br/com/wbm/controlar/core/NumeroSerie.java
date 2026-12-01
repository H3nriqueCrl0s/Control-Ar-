package br.com.wbm.controlar.core;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Número de série de uma válvula: sempre 4 dígitos, guardado como texto para
 * não perder zeros à esquerda (0042 continua 0042). ERS RF15.
 */
public record NumeroSerie(String valor) {
    private static final Pattern QUATRO_DIGITOS = Pattern.compile("\\d{4}");

    public NumeroSerie {
        Objects.requireNonNull(valor, "valor");
        if (!QUATRO_DIGITOS.matcher(valor).matches()) {
            throw new IllegalArgumentException("Número de série deve ter 4 dígitos: " + valor);
        }
    }

    /** Vazio quando o texto não é um número de série válido. */
    public static Optional<NumeroSerie> ler(String texto) {
        if (texto == null) {
            return Optional.empty();
        }
        String t = texto.strip();
        return QUATRO_DIGITOS.matcher(t).matches() ? Optional.of(new NumeroSerie(t)) : Optional.empty();
    }

    /** Aceito enquanto o operador digita: até 4 dígitos. */
    public static boolean parcialValido(String texto) {
        return texto != null && texto.matches("\\d{0,4}");
    }

    @Override
    public String toString() {
        return valor;
    }
}
