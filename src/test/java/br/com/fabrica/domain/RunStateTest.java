package br.com.fabrica.domain;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** O mapa de estados: nenhum caminho solto, e nenhum atalho fora dele. */
class RunStateTest {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");

    @ParameterizedTest
    @EnumSource
    void runRefusesEveryMoveOutsideTheMap(RunState from) {
        for (RunState to : RunState.values()) {
            var run = new Run(RunId.random(), "tarefa", from);
            if (from.next().contains(to)) {
                assertThat(run.moveTo(to, "motivo", T0).run().state()).isEqualTo(to);
            } else {
                assertThatThrownBy(() -> run.moveTo(to, "motivo", T0)).isInstanceOf(IllegalStateException.class);
            }
        }
    }

    /** De todo estado se chega a um fim, e todo estado é alcançável a partir de NEW. */
    @Test
    void everyStateIsReachableAndHasAWayToTheEnd() {
        assertThat(reachableFrom(RunState.NEW)).containsExactlyInAnyOrder(RunState.values());
        for (RunState state : RunState.values()) {
            assertThat(reachableFrom(state)).as("saída de %s", state).anyMatch(RunState::isTerminal);
        }
    }

    @Test
    void doneComesOnlyAfterReporting() {
        assertThat(RunState.values()).filteredOn(state -> state.next().contains(RunState.DONE))
                .containsExactly(RunState.REPORTING);
    }

    /** As condições ficam no Workflow: mover a execução por fora dele pularia todas. */
    @Test
    void onlyTheWorkflowMovesARun() {
        var production = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .withImportOption(location -> !location.contains("testFixtures")
                        && !location.contains("test-fixtures"))
                .importPackages("br.com.fabrica");

        noClasses().that().doNotBelongToAnyOf(Workflow.class, Run.class)
                .should().callMethodWhere(DescribedPredicate.describe("Run.moveTo", call ->
                        call.getTargetOwner().isEquivalentTo(Run.class) && call.getName().equals("moveTo")))
                .check(production);
    }

    private static EnumSet<RunState> reachableFrom(RunState start) {
        var seen = EnumSet.of(start);
        var queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            for (RunState next : queue.remove().next()) {
                if (seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return seen;
    }
}
