package br.com.wbm.controlar.comms;

import br.com.wbm.controlar.core.FalhaComunicacao;
import br.com.wbm.controlar.core.FuncaoLeitura;
import br.com.wbm.controlar.core.ResultadoLeitura;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QuadroModbusTest {
    private static byte[] hex(String s) {
        String[] p = s.split(" ");
        byte[] b = new byte[p.length];
        for (int i = 0; i < p.length; i++) {
            b[i] = (byte) Integer.parseInt(p[i], 16);
        }
        return b;
    }

    @Test
    void requisicaoComCrcDeReferencia() {
        // Exemplo clássico: ler 10 holding registers do escravo 1 a partir de 0 -> CRC C5 CD.
        assertArrayEquals(hex("01 03 00 00 00 0A C5 CD"),
                QuadroModbus.requisicaoLeitura(1, FuncaoLeitura.FC03, 0, 10));
    }

    @Test
    void requisicaoFuncao04ParaOMestre101() {
        byte[] q = QuadroModbus.requisicaoLeitura(101, FuncaoLeitura.FC04, 20, 20);
        assertEquals(101, q[0] & 0xFF);
        assertEquals(4, q[1]);
        assertEquals(20, q[3]);
        assertEquals(20, q[5]);
        assertEquals(true, QuadroModbus.crcValido(q, q.length));
    }

    @Test
    void decodificaResposta() throws FalhaComunicacao {
        byte[] r = {1, 3, 4, 0x00, 0x32, (byte) 0xFF, (byte) 0xFB, 0, 0};
        int crc = QuadroModbus.crc16(r, 7);
        r[7] = (byte) crc;
        r[8] = (byte) (crc >> 8);
        assertArrayEquals(new int[]{50, 0xFFFB}, QuadroModbus.decodificarResposta(r, 9, 1, FuncaoLeitura.FC03, 2));
    }

    @Test
    void excecaoModbusViraFalhaComCodigo() {
        byte[] r = {1, (byte) 0x84, 2, 0, 0};
        int crc = QuadroModbus.crc16(r, 3);
        r[3] = (byte) crc;
        r[4] = (byte) (crc >> 8);
        FalhaComunicacao f = assertThrows(FalhaComunicacao.class,
                () -> QuadroModbus.decodificarResposta(r, 5, 1, FuncaoLeitura.FC04, 1));
        assertEquals(ResultadoLeitura.EXCECAO_MODBUS, f.tipo());
        assertEquals("Exceção Modbus 2 (endereço inválido)", f.getMessage());
    }

    @Test
    void crcErradoERespostaDeOutroId() {
        byte[] r = {1, 3, 2, 0, 1, 0, 0};
        FalhaComunicacao crc = assertThrows(FalhaComunicacao.class,
                () -> QuadroModbus.decodificarResposta(r, 7, 1, FuncaoLeitura.FC03, 1));
        assertEquals(ResultadoLeitura.ERRO_CRC, crc.tipo());

        int c = QuadroModbus.crc16(r, 5);
        r[5] = (byte) c;
        r[6] = (byte) (c >> 8);
        FalhaComunicacao id = assertThrows(FalhaComunicacao.class,
                () -> QuadroModbus.decodificarResposta(r, 7, 2, FuncaoLeitura.FC03, 1));
        assertEquals(ResultadoLeitura.RESPOSTA_INVALIDA, id.tipo());
    }

    @Test
    void limitesDaRequisicao() {
        assertThrows(IllegalArgumentException.class, () -> QuadroModbus.requisicaoLeitura(0, FuncaoLeitura.FC03, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> QuadroModbus.requisicaoLeitura(1, FuncaoLeitura.FC03, 0, 126));
        assertThrows(IllegalArgumentException.class, () -> QuadroModbus.requisicaoLeitura(1, FuncaoLeitura.FC03, -1, 1));
    }

    @Test
    void montaEscritaDeUmRegistrador() {
        // Exemplo clássico: ID 1, função 06, endereço 1, valor 3 -> CRC 98 0B.
        assertArrayEquals(new byte[]{1, 6, 0, 1, 0, 3, (byte) 0x98, 0x0B}, QuadroModbus.requisicaoEscrita(1, 1, 3));
    }

    @Test
    void confereEcoDaEscrita() throws FalhaComunicacao {
        byte[] q = QuadroModbus.requisicaoEscrita(101, 11, 50);
        QuadroModbus.conferirEcoEscrita(q.clone(), 8, q);
        byte[] outro = QuadroModbus.requisicaoEscrita(101, 11, 51);
        assertThrows(FalhaComunicacao.class, () -> QuadroModbus.conferirEcoEscrita(outro, 8, q));
    }
}
