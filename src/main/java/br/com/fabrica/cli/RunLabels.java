package br.com.fabrica.cli;

import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;

/** Como uma execução aparece para quem usa o terminal. */
final class RunLabels {

    private RunLabels() {
    }

    /** O começo do id, que basta para escolher uma execução. */
    static String shortId(RunId id) {
        return id.toString().substring(0, 8);
    }

    static String of(RunState state) {
        return switch (state) {
            case NEW -> "criada";
            case ASKING -> "falta preparar as perguntas";
            case AWAITING_ANSWERS -> "esperando as suas respostas";
            case SPECIFYING -> "falta escrever a spec";
            case AWAITING_SPEC_APPROVAL -> "esperando você aprovar a spec";
            case PLANNING -> "spec aprovada";
            case AWAITING_PLAN_APPROVAL -> "esperando você aprovar o plano";
            case TESTGEN -> "escrevendo os testes";
            case BUILDING -> "escrevendo o código";
            case VERIFYING -> "verificando";
            case FIXING -> "corrigindo";
            case REVIEWING -> "revisando";
            case REPORTING -> "montando o relatório";
            case DONE -> "pronta";
            case ESCALATED -> "passada para uma pessoa";
            case ABORTED -> "parada pelo limite de tokens ou de tempo";
            case FAILED -> "parada por falha da máquina";
            case VIOLATION -> "parada por quebra de regra de segurança";
        };
    }
}
