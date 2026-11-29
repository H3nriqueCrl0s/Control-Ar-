package br.com.wbm.controlar.core;

/** Como o card e o relatório tratam um código de erro da válvula (ERS 5.2). */
public enum CategoriaErro {
    OK,
    ERRO_VALVULA,
    SEM_COMUNICACAO,
    SIMULACAO,
    MANUAL_LOCAL,
    DESCONHECIDO
}
