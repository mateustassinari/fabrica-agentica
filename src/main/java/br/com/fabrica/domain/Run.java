package br.com.fabrica.domain;

import java.time.Instant;

/**
 * Uma execução, o estado em que ela está e o que já aconteceu nela.
 *
 * <p>Mudar de estado devolve uma {@link Transition}, que junta a execução nova e o evento. Como só
 * uma transição pode ser salva, não existe mudança de estado sem registro. Quem decide a mudança é
 * o {@link Workflow}.
 */
public record Run(RunId id, String task, RunState state, Progress progress) {

    public Run {
        if (task.isBlank()) {
            throw new IllegalArgumentException("A execução precisa de uma tarefa");
        }
    }

    public Run(RunId id, String task, RunState state) {
        this(id, task, state, Progress.NONE);
    }

    public static Transition start(RunId id, String task, Instant at) {
        var run = new Run(id, task, RunState.NEW);
        return new Transition(run, new RunEvent(id, null, RunState.NEW, "execução criada", at));
    }

    /** Passa para outro estado. De um estado final não se sai. */
    public Transition moveTo(RunState next, String reason, Instant at) {
        return moveTo(next, progress, reason, at);
    }

    Transition moveTo(RunState next, Progress newProgress, String reason, Instant at) {
        if (state.isTerminal()) {
            throw new IllegalStateException("A execução já terminou em " + state + "; não pode ir para " + next);
        }
        if (!state.next().contains(next)) {
            throw new IllegalStateException("De " + state + " não se vai para " + next);
        }
        return new Transition(new Run(id, task, next, newProgress), new RunEvent(id, state, next, reason, at));
    }
}
