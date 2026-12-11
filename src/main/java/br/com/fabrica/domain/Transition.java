package br.com.fabrica.domain;

/** A execução depois da mudança e o evento que a registra, sempre salvos juntos. */
public record Transition(Run run, RunEvent event) {

    public Transition {
        if (!event.runId().equals(run.id()) || event.to() != run.state()) {
            throw new IllegalArgumentException("O evento não corresponde à execução");
        }
    }
}
