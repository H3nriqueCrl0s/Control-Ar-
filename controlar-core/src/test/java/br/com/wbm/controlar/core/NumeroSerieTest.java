package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NumeroSerieTest {
    @Test
    void preservaZerosAEsquerda() {
        assertEquals("0042", NumeroSerie.ler(" 0042 ").orElseThrow().toString());
    }

    @Test
    void recusaTamanhoOuLetras() {
        assertTrue(NumeroSerie.ler("42").isEmpty());
        assertTrue(NumeroSerie.ler("12345").isEmpty());
        assertTrue(NumeroSerie.ler("12a4").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new NumeroSerie("042"));
    }

    @Test
    void validacaoEnquantoDigita() {
        assertTrue(NumeroSerie.parcialValido(""));
        assertTrue(NumeroSerie.parcialValido("004"));
        assertFalse(NumeroSerie.parcialValido("00423"));
        assertFalse(NumeroSerie.parcialValido("0x"));
    }
}
