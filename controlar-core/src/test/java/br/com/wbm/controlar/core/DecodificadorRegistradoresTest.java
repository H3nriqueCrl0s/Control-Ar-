package br.com.wbm.controlar.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DecodificadorRegistradoresTest {
    private final MapaRegistradores mapa = MapaRegistradores.padrao();

    @Test
    void montaUmaLeituraPorValvula() {
        List<LeituraValvula> l = DecodificadorRegistradores.decodificar(mapa, 2,
                new int[]{0, 7}, new int[]{50, 0}, new int[]{31, 29}, new int[]{50, 150});
        assertEquals(new LeituraValvula(1, 50, 50, 0, 31), l.get(0));
        assertEquals(new LeituraValvula(2, 150, 0, 7, 29), l.get(1));
        assertEquals(true, l.get(1).emStandby());
    }

    @Test
    void temperaturaNegativaEmComplementoDeDois() {
        List<LeituraValvula> l = DecodificadorRegistradores.decodificar(mapa, 1,
                new int[]{0}, new int[]{0}, new int[]{0xFFFB}, new int[]{0});
        assertEquals(-5, l.get(0).temperatura());
    }

    @Test
    void recusaBlocoCurto() {
        assertThrows(IllegalArgumentException.class, () -> DecodificadorRegistradores.decodificar(mapa, 3,
                new int[]{0, 0}, new int[3], new int[3], new int[3]));
    }
}
