package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComandoSetpointTest {
    @Test
    void aceitaSoOQueOMestreAceita() {
        assertTrue(ComandoSetpoint.valido(1));
        assertTrue(ComandoSetpoint.valido(100));
        assertTrue(ComandoSetpoint.valido(150));
        assertTrue(ComandoSetpoint.valido(199));
        assertTrue(ComandoSetpoint.valido(250));
        assertFalse(ComandoSetpoint.valido(0));
        assertFalse(ComandoSetpoint.valido(101));
        assertFalse(ComandoSetpoint.valido(200));
        assertThrows(IllegalArgumentException.class, () -> ComandoSetpoint.validar(21, 50));
    }

    @Test
    void enderecoERegistrador() {
        assertEquals(0, ComandoSetpoint.endereco(1));
        assertEquals(40012, ComandoSetpoint.registrador(12));
        assertEquals("150 (standby)", ComandoSetpoint.descrever(150));
        assertEquals("50 %", ComandoSetpoint.descrever(50));
    }
}
