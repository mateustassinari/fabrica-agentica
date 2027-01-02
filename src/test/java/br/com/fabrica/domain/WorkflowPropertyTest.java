package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.domain.StepResult.Answered;
import br.com.fabrica.domain.StepResult.Approved;
import br.com.fabrica.domain.StepResult.CodeWritten;
import br.com.fabrica.domain.StepResult.Green;
import br.com.fabrica.domain.StepResult.InfrastructureFailed;
import br.com.fabrica.domain.StepResult.Planned;
import br.com.fabrica.domain.StepResult.Prepared;
import br.com.fabrica.domain.StepResult.QuestionsReady;
import br.com.fabrica.domain.StepResult.Red;
import br.com.fabrica.domain.StepResult.Rejected;
import br.com.fabrica.domain.StepResult.Reported;
import br.com.fabrica.domain.StepResult.Reviewed;
import br.com.fabrica.domain.StepResult.SecurityViolated;
import br.com.fabrica.domain.StepResult.SpecEdited;
import br.com.fabrica.domain.StepResult.SpecWritten;
import br.com.fabrica.domain.StepResult.StepInterrupted;
import br.com.fabrica.domain.StepResult.TestsWritten;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jetbrains.jetCheck.Generator;
import org.jetbrains.jetCheck.IntDistribution;
import org.jetbrains.jetCheck.PropertyChecker;
import org.junit.jupiter.api.Test;

/**
 * Garantias que valem em qualquer execução, conferidas em milhares de sequências aleatórias. Quando uma
 * quebra, o jetCheck encolhe a sequência até o menor caso que ainda falha e mostra a semente para repetir.
 */
class WorkflowPropertyTest {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");
    private static final int SEQUENCES = 5_000;

    /** Um passo sorteado: qual resultado, com que conteúdo e a que custo. */
    private record Choice(int kind, int content, int tokens, int minutes) {
    }

    /** Uma execução sorteada: os limites e os passos. */
    private record Scenario(Limits limits, List<Choice> choices) {
    }

    private static final Generator<Choice> CHOICES = Generator.from(data -> new Choice(
            data.generate(Generator.integers(0, 99)),
            // Poucos conteúdos diferentes, para erros e specs se repetirem bastante.
            data.generate(Generator.integers(0, 2)),
            data.generate(Generator.integers(0, 30)),
            data.generate(Generator.integers(0, 10))));

    private static final Generator<Scenario> SCENARIOS = Generator.from(data -> new Scenario(
            new Limits(data.generate(Generator.integers(0, 6)), data.generate(Generator.integers(50, 1_000)),
                    Duration.ofMinutes(data.generate(Generator.integers(20, 400)))),
            data.generate(Generator.listsOf(IntDistribution.uniform(10, 80), CHOICES))));

    @Test
    void doneOnlyWithGreenVerificationOfTheFinalArtifact() {
        check(history -> {
            if (history.last().state() != RunState.DONE) {
                return;
            }
            var greens = history.results.stream().filter(Green.class::isInstance).map(Green.class::cast).toList();
            var written = history.results.stream().filter(CodeWritten.class::isInstance).map(CodeWritten.class::cast)
                    .toList();
            assertThat(greens).isNotEmpty();
            assertThat(greens.getLast().artifact()).isEqualTo(written.getLast().artifact());
            assertThat(history.results.lastIndexOf(greens.getLast()))
                    .isGreaterThan(history.results.lastIndexOf(written.getLast()));
        });
    }

    @Test
    void codeIsOnlyWrittenWithTheCurrentSpecAndPlanApproved() {
        check(history -> {
            for (int i = 0; i < history.results.size(); i++) {
                if (history.runs.get(i + 1).state() != RunState.BUILDING) {
                    continue;
                }
                var before = history.results.subList(0, i + 1);
                var planned = before.stream().filter(Planned.class::isInstance).map(Planned.class::cast)
                        .toList().getLast();
                assertThat(lastApproved(before, Gate.SPEC)).isEqualTo(currentSpec(before));
                assertThat(lastApproved(before, Gate.PLAN)).isEqualTo(planned.plan());
            }
        });
    }

    @Test
    void fixesNeverExceedTheLimit() {
        check(history -> {
            long fixes = history.runs.stream().filter(run -> run.state() == RunState.FIXING).count();
            assertThat(fixes).isLessThanOrEqualTo(history.limits.maxFixes());
        });
    }

    @Test
    void noStepStartsWithoutBudget() {
        var withModel = EnumSet.of(RunState.ASKING, RunState.SPECIFYING, RunState.PLANNING, RunState.TESTGEN,
                RunState.BUILDING, RunState.FIXING);
        check(history -> {
            long tokens = 0;
            var time = Duration.ZERO;
            for (int i = 0; i < history.results.size(); i++) {
                tokens += history.results.get(i).spent().tokens();
                time = time.plus(history.results.get(i).spent().time());
                var state = history.runs.get(i + 1).state();
                if (withModel.contains(state)) {
                    assertThat(tokens).isLessThan(history.limits.maxTokens());
                }
                if (!state.isTerminal()) {
                    assertThat(time).isLessThanOrEqualTo(history.limits.maxTime());
                }
            }
        });
    }

    @Test
    void repeatedErrorsNeverGetAnotherFix() {
        check(history -> {
            var errors = new ArrayList<ContentHash>();
            for (int i = 0; i < history.results.size(); i++) {
                if (!(history.results.get(i) instanceof Red red)) {
                    continue;
                }
                errors.add(red.error());
                int n = errors.size();
                boolean same = n >= 3 && errors.subList(n - 3, n).stream().distinct().count() == 1;
                boolean alternating = n >= 4 && errors.subList(n - 4, n - 2).equals(errors.subList(n - 2, n));
                if (same || alternating) {
                    assertThat(history.runs.get(i + 1).state()).isEqualTo(RunState.ESCALATED);
                }
            }
        });
    }

    @Test
    void everyTransitionLeavesOneEventThatContinuesThePrevious() {
        check(history -> {
            assertThat(history.events).hasSize(history.runs.size());
            for (int i = 1; i < history.events.size(); i++) {
                assertThat(history.events.get(i).from()).isEqualTo(history.events.get(i - 1).to());
                assertThat(history.events.get(i).to()).isEqualTo(history.runs.get(i).state());
                assertThat(history.events.get(i).reason()).isNotBlank();
            }
        });
    }

    /** Os sorteios precisam passar por todos os estados: sem isso, as garantias acima não provariam nada. */
    @Test
    void sequencesReachEveryState() {
        var seen = EnumSet.noneOf(RunState.class);
        check(history -> history.runs.forEach(run -> seen.add(run.state())));

        assertThat(seen).containsExactlyInAnyOrder(RunState.values());
    }

    /** A última versão da spec, escrita pelo Planner ou editada pela pessoa. */
    private static ContentHash currentSpec(List<StepResult> results) {
        return results.stream().flatMap(result -> switch (result) {
            case SpecWritten written -> Stream.of(written.spec());
            case SpecEdited edited -> Stream.of(edited.spec());
            default -> Stream.<ContentHash>empty();
        }).toList().getLast();
    }

    private static ContentHash lastApproved(List<StepResult> results, Gate gate) {
        return results.stream().filter(Approved.class::isInstance).map(result -> ((Approved) result).approval())
                .filter(approval -> approval.gate() == gate).toList().getLast().approvedHash();
    }

    private static void check(Consumer<History> property) {
        PropertyChecker.customized().withIterationCount(SEQUENCES).forAll(SCENARIOS, scenario -> {
            property.accept(History.of(scenario));
            return true;
        });
    }

    /** O que aconteceu em uma execução: {@code runs.get(0)} é a criação, e cada resultado leva à seguinte. */
    private static final class History {
        private final Limits limits;
        private final List<Run> runs = new ArrayList<>();
        private final List<RunEvent> events = new ArrayList<>();
        private final List<StepResult> results = new ArrayList<>();

        private History(Limits limits) {
            this.limits = limits;
        }

        static History of(Scenario scenario) {
            var history = new History(scenario.limits());
            var workflow = new Workflow(scenario.limits());
            history.add(Run.start(RunId.random(), "tarefa", T0));
            for (int i = 0; i < scenario.choices().size() && !history.last().state().isTerminal(); i++) {
                var result = resultFor(history.last(), scenario.choices().get(i), i);
                history.results.add(result);
                history.add(workflow.advance(history.last(), result, T0.plusSeconds(i)));
            }
            return history;
        }

        private void add(Transition transition) {
            runs.add(transition.run());
            events.add(transition.event());
        }

        Run last() {
            return runs.getLast();
        }

        /** Um resultado possível para o estado atual. Falhas de infraestrutura e de segurança são raras. */
        private static StepResult resultFor(Run run, Choice choice, int step) {
            var spent = new Spent(choice.tokens(), Duration.ofMinutes(choice.minutes()));
            var state = run.state();
            if (choice.kind() == 99 && state.next().contains(RunState.VIOLATION)) {
                return new SecurityViolated("acesso à rede", spent);
            }
            if (choice.kind() == 98 && state.next().contains(RunState.FAILED)) {
                return new InfrastructureFailed("Docker parado", spent);
            }
            boolean good = choice.kind() < 50;
            var progress = run.progress();
            return switch (state) {
                case NEW -> new Prepared(spent);
                case ASKING -> choice.kind() > 90 ? new StepInterrupted("limite de uso", spent)
                        : new QuestionsReady(choice.content(), spent);
                case AWAITING_ANSWERS -> new Answered(choice.kind() > 80);
                case SPECIFYING -> choice.kind() > 90 ? new StepInterrupted("limite de uso", spent)
                        : new SpecWritten(ContentHash.of("spec " + choice.content()), spent);
                case AWAITING_SPEC_APPROVAL -> choice.kind() > 80
                        ? new SpecEdited(ContentHash.of("spec " + choice.content()))
                        : good ? approve(Gate.SPEC, progress.spec()) : new Rejected("não");
                case PLANNING -> choice.kind() > 80 ? new SpecEdited(ContentHash.of("spec " + choice.content()))
                        : new Planned(ContentHash.of("plano " + step), spent);
                case AWAITING_PLAN_APPROVAL -> good ? approve(Gate.PLAN, progress.plan()) : new Rejected("não");
                case TESTGEN -> new TestsWritten(spent);
                case BUILDING, FIXING -> new CodeWritten(ContentHash.of("código " + step), spent);
                case VERIFYING -> choice.kind() < 20 ? new Green(progress.artifact(), spent)
                        : new Red(progress.artifact(), ContentHash.of("erro " + choice.content()), spent);
                case REVIEWING -> new Reviewed(spent);
                case REPORTING -> new Reported(progress.artifact(), spent);
                case DONE, ESCALATED, ABORTED, FAILED, VIOLATION -> throw new IllegalStateException("Terminou");
            };
        }

        private static Approved approve(Gate gate, ContentHash content) {
            return new Approved(new Approval(gate, content, "pessoa", T0));
        }
    }
}
