package br.com.fabrica.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.Limits;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunEvent;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.domain.Spent;
import br.com.fabrica.domain.StepResult;
import br.com.fabrica.domain.StepResult.Answered;
import br.com.fabrica.domain.StepResult.Approved;
import br.com.fabrica.domain.StepResult.CodeWritten;
import br.com.fabrica.domain.StepResult.Green;
import br.com.fabrica.domain.StepResult.Planned;
import br.com.fabrica.domain.StepResult.Prepared;
import br.com.fabrica.domain.StepResult.QuestionsReady;
import br.com.fabrica.domain.StepResult.Red;
import br.com.fabrica.domain.StepResult.Rejected;
import br.com.fabrica.domain.StepResult.Reported;
import br.com.fabrica.domain.StepResult.Reviewed;
import br.com.fabrica.domain.StepResult.SpecEdited;
import br.com.fabrica.domain.StepResult.SpecWritten;
import br.com.fabrica.domain.StepResult.StepInterrupted;
import br.com.fabrica.domain.StepResult.TestsWritten;
import br.com.fabrica.domain.Workflow;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
        var planning = created.run().moveTo(RunState.ASKING, "começou", T0.plusSeconds(1));

        state.save(created);
        state.save(planning);

        assertThat(state.find(id)).contains(planning.run());
        assertThat(state.events(id)).containsExactly(created.event(), planning.event());
    }

    /** Passa por recusas, aprovações, erros e correções: todo o progresso precisa voltar igual. */
    @Test
    void everyStepOfALongRunComesBackAsSaved() {
        StatePort state = state();
        var workflow = new Workflow(new Limits(5, 1_000, Duration.ofHours(1)));
        var draft = ContentHash.of("rascunho");
        var spec = ContentHash.of("spec");
        var plan = ContentHash.of("plano");
        var spent = new Spent(7, Duration.ofNanos(1_234_567_891));
        var transition = Run.start(RunId.random(), "tarefa com ' aspas e ação", T0);
        state.save(transition);
        var events = new ArrayList<>(List.of(transition.event()));

        for (StepResult result : List.of(
                new Prepared(spent),
                new StepInterrupted("limite de uso", spent),
                new QuestionsReady(2, spent),
                new Answered(true),
                new QuestionsReady(1, spent),
                new Answered(false),
                new SpecWritten(draft, spent),
                new Approved(new Approval(Gate.SPEC, draft, "pessoa", T0)),
                new Planned(plan, spent),
                new Rejected("plano grande demais"),
                new SpecEdited(ContentHash.of("outro rascunho")),
                new Rejected("falta um caso"),
                new SpecWritten(spec, spent),
                new Approved(new Approval(Gate.SPEC, spec, "pessoa", T0.plusNanos(123))),
                new Planned(plan, spent),
                new Approved(new Approval(Gate.PLAN, plan, "pessoa", T0.plusNanos(456))),
                new TestsWritten(spent),
                new CodeWritten(ContentHash.of("v1"), spent),
                new Red(ContentHash.of("v1"), ContentHash.of("erro A"), spent),
                new CodeWritten(ContentHash.of("v2"), spent),
                new Red(ContentHash.of("v2"), ContentHash.of("erro B"), spent),
                new CodeWritten(ContentHash.of("v3"), spent),
                new Red(ContentHash.of("v3"), ContentHash.of("erro B"), spent),
                new CodeWritten(ContentHash.of("v4"), spent),
                new Green(ContentHash.of("v4"), spent),
                new Reviewed(spent),
                new Reported(ContentHash.of("v4"), spent))) {
            var saved = state.find(transition.run().id()).orElseThrow();
            transition = workflow.advance(saved, result, T0.plusSeconds(events.size()));
            state.save(transition);
            events.add(transition.event());

            assertThat(state.find(saved.id())).contains(transition.run());
        }
        assertThat(transition.run().state()).isEqualTo(RunState.DONE);
        assertThat(state.events(transition.run().id())).containsExactlyElementsOf(events);
    }

    @Test
    void refusesATransitionThatDoesNotStartFromTheSavedState() {
        StatePort state = state();
        var created = Run.start(RunId.random(), "tarefa", T0);
        state.save(created);
        var first = created.run().moveTo(RunState.ASKING, "um comando", T0);
        var late = created.run().moveTo(RunState.FAILED, "outro comando, com a execução antiga", T0);
        state.save(first);

        assertThatThrownBy(() -> state.save(late)).isInstanceOf(IllegalStateException.class);

        assertThat(state.find(created.run().id())).contains(first.run());
        assertThat(state.events(created.run().id())).containsExactly(created.event(), first.event());
    }

    @Test
    void refusesToCreateTheSameRunTwice() {
        StatePort state = state();
        var created = Run.start(RunId.random(), "tarefa", T0);
        state.save(created);

        assertThatThrownBy(() -> state.save(created)).isInstanceOf(IllegalStateException.class);
        assertThat(state.events(created.run().id())).hasSize(1);
    }

    @Test
    void refusesToMoveARunThatWasNeverSaved() {
        var moved = Run.start(RunId.random(), "tarefa", T0).run().moveTo(RunState.ASKING, "começou", T0);

        assertThatThrownBy(() -> state().save(moved)).isInstanceOf(IllegalStateException.class);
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
    void listsEveryRunFromNewestToOldest() {
        StatePort state = state();
        var first = Run.start(RunId.random(), "uma", T0);
        var second = Run.start(RunId.random(), "outra", T0);
        state.save(first);
        state.save(second);
        var moved = first.run().moveTo(RunState.ASKING, "começou", T0);
        state.save(moved);

        assertThat(state.all()).containsExactly(second.run(), moved.run());
    }

    @Test
    void unknownRunIsEmpty() {
        assertThat(state().find(RunId.random())).isEmpty();
        assertThat(state().events(RunId.random())).isEmpty();
    }
}
