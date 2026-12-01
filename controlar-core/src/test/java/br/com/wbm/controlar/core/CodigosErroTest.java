package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CodigosErroTest {
    @Test
    void classificaFaixasConhecidas() {
        assertEquals(CategoriaErro.OK, CodigosErro.classificar(0));
        assertEquals(CategoriaErro.ERRO_VALVULA, CodigosErro.classificar(3));
        assertEquals(CategoriaErro.SEM_COMUNICACAO, CodigosErro.classificar(7));
        assertEquals(CategoriaErro.SIMULACAO, CodigosErro.classificar(22));
        assertEquals(CategoriaErro.MANUAL_LOCAL, CodigosErro.classificar(30));
        assertEquals(CategoriaErro.DESCONHECIDO, CodigosErro.classificar(8));
    }

    @Test
    void descreveComErroBase() {
        assertEquals("Manual local (erro 2)", CodigosErro.descrever(32));
        assertEquals("Em simulação", CodigosErro.descrever(20));
        assertEquals("Válvula sem comunicação", CodigosErro.descrever(7));
    }
}
