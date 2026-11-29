package br.com.wbm.controlar.core;

/**
 * Interpretação dos códigos de erro publicados pelo mestre (registradores 30001 a 30020).
 * Tabela preliminar, tirada do firmware do mestre rev2_4: validar com a eletrônica (Etapa 2).
 */
public final class CodigosErro {
    private CodigosErro() {
    }

    public static CategoriaErro classificar(int codigo) {
        if (codigo == 0) {
            return CategoriaErro.OK;
        }
        if (codigo >= 1 && codigo <= 6) {
            return CategoriaErro.ERRO_VALVULA;
        }
        if (codigo == 7) {
            return CategoriaErro.SEM_COMUNICACAO;
        }
        if (codigo >= 20 && codigo <= 27) {
            return CategoriaErro.SIMULACAO;
        }
        if (codigo >= 30 && codigo <= 39) {
            return CategoriaErro.MANUAL_LOCAL;
        }
        return CategoriaErro.DESCONHECIDO;
    }

    public static String descrever(int codigo) {
        return switch (classificar(codigo)) {
            case OK -> "Sem erro";
            case ERRO_VALVULA -> "Erro " + codigo + " da válvula";
            case SEM_COMUNICACAO -> "Válvula sem comunicação";
            case SIMULACAO -> "Em simulação" + sufixo(codigo - 20);
            case MANUAL_LOCAL -> codigo == 39 ? "Modo manual" : "Manual local" + sufixo(codigo - 30);
            case DESCONHECIDO -> "Código desconhecido " + codigo;
        };
    }

    private static String sufixo(int erroBase) {
        return erroBase == 0 ? "" : " (erro " + erroBase + ")";
    }
}
