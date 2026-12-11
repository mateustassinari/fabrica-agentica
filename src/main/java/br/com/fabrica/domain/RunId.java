package br.com.fabrica.domain;

import java.util.UUID;

/** Identifica uma execução: uma tarefa percorrendo o fluxo do começo ao fim. */
public record RunId(UUID value) {

    public static RunId random() {
        return new RunId(UUID.randomUUID());
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
