package br.com.fabrica.contract;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunEvent;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * O que toda implementação de {@link StatePort} precisa cumprir. O fake e o adaptador real herdam
 * estes testes, para o fake não prometer algo que o banco não faz.
 */
public abstract class StatePortContract {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");

    protected abstract StatePort state();

    @Test
    void savesRunTogetherWithItsEvents() {
        StatePort state = state();
        var id = RunId.random();
        var created = Run.start(id, "tarefa", T0);
        var planning = created.run().moveTo(RunState.PLANNING, "começou", T0.plusSeconds(1));

        state.save(created);
        state.save(planning);

        assertThat(state.find(id)).contains(planning.run());
        assertThat(state.events(id)).containsExactly(created.event(), planning.event());
    }

    @Test
    void keepsRunsApart() {
        StatePort state = state();
        var first = Run.start(RunId.random(), "uma", T0);
        var second = Run.start(RunId.random(), "outra", T0);

        state.save(first);
        state.save(second);

        assertThat(state.find(first.run().id())).contains(first.run());
        assertThat(state.events(second.run().id())).extracting(RunEvent::runId).containsExactly(second.run().id());
    }

    @Test
    void unknownRunIsEmpty() {
        assertThat(state().find(RunId.random())).isEmpty();
        assertThat(state().events(RunId.random())).isEmpty();
    }
}
