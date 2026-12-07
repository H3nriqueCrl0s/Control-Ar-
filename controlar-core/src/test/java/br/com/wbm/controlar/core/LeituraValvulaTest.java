package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeituraValvulaTest {
    @Test
    void setpointZeroEhValvulaNaoCadastradaNoMestre() {
        // Registradores zerados: o mestre não escreve nada para válvulas acima da quantidade cadastrada.
        assertTrue(new LeituraValvula(7, 0, 0, 0, 0).naoCadastrada());
        // Cadastradas: setpoint sempre 1 a 100 ou 150, mesmo fechada (posição 0) ou offline (erro 7).
        assertFalse(new LeituraValvula(1, 1, 0, 0, 25).naoCadastrada());
        assertFalse(new LeituraValvula(2, 150, 0, 7, 0).naoCadastrada());
        assertFalse(new LeituraValvula(3, 100, 100, 0, 30).naoCadastrada());
    }
}
