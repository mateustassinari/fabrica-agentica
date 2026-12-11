package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RunTest {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");

    @Test
    void startsInNewWithCreationEvent() {
        var created = Run.start(RunId.random(), "tarefa", T0);

        assertThat(created.run().state()).isEqualTo(RunState.NEW);
        assertThat(created.event().from()).isNull();
        assertThat(created.event().to()).isEqualTo(RunState.NEW);
    }

    @Test
    void everyMoveCarriesItsEvent() {
        var run = Run.start(RunId.random(), "tarefa", T0).run();

        var moved = run.moveTo(RunState.PLANNING, "começou", T0);

        assertThat(moved.run().state()).isEqualTo(RunState.PLANNING);
        assertThat(moved.event()).isEqualTo(new RunEvent(run.id(), RunState.NEW, RunState.PLANNING, "começou", T0));
    }

    @ParameterizedTest
    @EnumSource(names = {"DONE", "ESCALATED", "ABORTED", "FAILED", "VIOLATION"})
    void terminalStatesCannotBeLeft(RunState terminal) {
        var run = new Run(RunId.random(), "tarefa", terminal);

        assertThat(terminal.isTerminal()).isTrue();
        assertThatThrownBy(() -> run.moveTo(RunState.BUILDING, "de novo", T0))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void transitionRejectsEventFromAnotherRun() {
        var run = new Run(RunId.random(), "tarefa", RunState.PLANNING);
        var foreign = new RunEvent(RunId.random(), RunState.NEW, RunState.PLANNING, "x", T0);

        assertThatThrownBy(() -> new Transition(run, foreign)).isInstanceOf(IllegalArgumentException.class);
    }
}
