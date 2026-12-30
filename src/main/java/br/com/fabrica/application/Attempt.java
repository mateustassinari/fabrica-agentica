package br.com.fabrica.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

/**
 * Uma tentativa de uma rodada, já com a nota.
 *
 * @param number posição na rodada, a partir de 1; conta também as que não foram avaliadas
 * @param trial registro do trabalho do agente; vazio se a tentativa foi interrompida
 * @param hiddenPassed quantos testes escondidos passaram; 0 se não rodaram
 * @param returns quantas vezes um teste vermelho mandou o agente de volta
 * @param reasons por que não acertou
 */
public record Attempt(int number, Grade grade, String trial, int hiddenPassed, long tokens, BigDecimal costUsd,
        Duration took, long returns, List<String> reasons) {

    public Attempt {
        reasons = List.copyOf(reasons);
    }

    public enum Grade {
        /** O Verificador aprovou e todos os testes escondidos passaram. */
        SUCCESS,
        FAILURE,
        /** A máquina ou o limite de uso da conta impediu a avaliação. Não conta, e a rodada faz outra. */
        NOT_EVALUATED
    }

    /** Uma tentativa que começou e não terminou, como quando a Fábrica foi fechada no meio. */
    public static Attempt interrupted(int number) {
        return new Attempt(number, Grade.NOT_EVALUATED, "", 0, 0, BigDecimal.ZERO, Duration.ZERO, 0,
                List.of("Interrompida antes de terminar"));
    }

    public boolean counts() {
        return grade != Grade.NOT_EVALUATED;
    }
}
