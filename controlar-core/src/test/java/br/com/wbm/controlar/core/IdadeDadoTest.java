package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdadeDadoTest {
    private final Instant t0 = Instant.parse("2026-11-30T16:00:00Z");

    @Test
    void contaDesdeAPrimeiraLeituraAteMudar() {
        IdadeDado idade = new IdadeDado();
        assertEquals("", idade.texto(t0));
        LeituraValvula a = new LeituraValvula(12, 50, 48, 0, 25);
        assertFalse(idade.registrar(a, t0));
        assertFalse(idade.registrar(a, t0.plusSeconds(30)));
        assertEquals("sem mudança há 2 min", idade.texto(t0.plusSeconds(150)));

        LeituraValvula b = new LeituraValvula(12, 50, 50, 0, 25);
        assertTrue(idade.registrar(b, t0.plusSeconds(170)));
        assertEquals("mudou há 10 s", idade.texto(t0.plusSeconds(180)));
    }

    @Test
    void formataHoras() {
        assertEquals("0 s", IdadeDado.formatar(Duration.ofSeconds(-3)));
        assertEquals("1 h 5 min", IdadeDado.formatar(Duration.ofMinutes(65)));
    }
}
