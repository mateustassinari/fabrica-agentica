package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Cada regra do ADR 6 com um caso concreto. As sequências aleatórias ficam em {@link WorkflowPropertyTest}. */
class WorkflowTest {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");
    private static final Spent SMALL = new Spent(10, Duration.ofMinutes(1));
    private static final ContentHash SPEC = ContentHash.of("spec");
    private static final ContentHash PLAN = ContentHash.of("plano");
    private static final ContentHash ERROR_A = ContentHash.of("erro A");
    private static final ContentHash ERROR_B = ContentHash.of("erro B");

    private final Workflow workflow = new Workflow(new Limits(10, 10_000, Duration.ofHours(10)));

    @Test
    void happyPathVisitsEveryStageInOrder() {
        var run = Run.start(RunId.random(), "tarefa", T0).run();
        var visited = new ArrayList<RunState>();
        for (StepResult result : List.of(new Prepared(SMALL), new QuestionsReady(2, SMALL), new Answered(false),
                new SpecWritten(SPEC, SMALL), approve(Gate.SPEC, SPEC), new Planned(PLAN, SMALL),
                approve(Gate.PLAN, PLAN), new TestsWritten(SMALL), code(1), green(1), new Reviewed(SMALL),
                new Reported(artifact(1), SMALL))) {
            run = workflow.advance(run, result, T0).run();
            visited.add(run.state());
        }

        assertThat(visited).containsExactly(RunState.ASKING, RunState.AWAITING_ANSWERS, RunState.SPECIFYING,
                RunState.AWAITING_SPEC_APPROVAL, RunState.PLANNING, RunState.AWAITING_PLAN_APPROVAL, RunState.TESTGEN, RunState.BUILDING, RunState.VERIFYING,
                RunState.REVIEWING, RunState.REPORTING, RunState.DONE);
        assertThat(run.progress().spent()).isEqualTo(new Spent(90, Duration.ofMinutes(9)));
    }

    // Recusa

    @Test
    void rejectedSpecGoesBackToThePlannerWithTheComment() {
        var run = awaitingSpecApproval();

        var transition = workflow.advance(run, new Rejected("falta o caso de código inválido"), T0);

        assertThat(transition.run().state()).isEqualTo(RunState.SPECIFYING);
        assertThat(transition.event().reason()).contains("falta o caso de código inválido");
    }

    @Test
    void rejectedPlanKeepsTheSpecApprovedWhileItDoesNotChange() {
        var rejected = after(workflow, awaitingSpecApproval(), approve(Gate.SPEC, SPEC), new Planned(PLAN, SMALL),
                new Rejected("plano grande demais"));
        var otherPlan = ContentHash.of("plano menor");

        var sameSpec = workflow.advance(rejected, new Planned(otherPlan, SMALL), T0).run();
        var changedSpec = workflow.advance(rejected, new SpecEdited(ContentHash.of("spec 2")), T0).run();

        assertThat(sameSpec.state()).isEqualTo(RunState.AWAITING_PLAN_APPROVAL);
        assertThat(changedSpec.state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);
    }

    @Test
    void rejectedSpecNeedsApprovalAgainEvenWithTheSameContent() {
        var run = after(workflow, awaitingSpecApproval(), new Rejected("não"), new SpecWritten(SPEC, SMALL));

        assertThat(run.state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);
        assertThat(run.progress().specApproved()).isFalse();
    }

    @Test
    void rejectionDiscardsAnEarlierApproval() {
        var backToTheApprovedSpec = after(workflow, awaitingSpecApproval(), approve(Gate.SPEC, SPEC),
                new Planned(PLAN, SMALL), new Rejected("plano ruim"), new SpecEdited(ContentHash.of("spec 2")),
                new Rejected("spec 2 ruim"), new SpecWritten(SPEC, SMALL));

        assertThat(backToTheApprovedSpec.state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);
        assertThat(backToTheApprovedSpec.progress().specApproved()).isFalse();
    }

    @Test
    void approvalOfAnotherVersionIsRefused() {
        var run = awaitingSpecApproval();

        assertThatThrownBy(() -> workflow.advance(run, approve(Gate.SPEC, ContentHash.of("outra")), T0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> workflow.advance(run, approve(Gate.PLAN, PLAN), T0))
                .isInstanceOf(IllegalStateException.class);
    }

    // Perguntas e edição da spec (ADR 15)

    @Test
    void withoutQuestionsNobodyWaitsForAnswers() {
        assertThat(after(workflow, new Prepared(SMALL), new QuestionsReady(0, SMALL)).state())
                .isEqualTo(RunState.SPECIFYING);
    }

    @Test
    void answersMayOpenAnotherRoundOfQuestions() {
        var again = after(workflow, new Prepared(SMALL), new QuestionsReady(2, SMALL), new Answered(true));

        assertThat(again.state()).isEqualTo(RunState.ASKING);
        assertThat(after(workflow, again, new QuestionsReady(0, SMALL)).state()).isEqualTo(RunState.SPECIFYING);
    }

    /** A pessoa edita e aprova: o que vale é o texto novo, e nada da versão anterior. */
    @Test
    void editedSpecIsTheOneToApprove() {
        var edited = ContentHash.of("spec editada");
        var run = after(workflow, awaitingSpecApproval(), new SpecEdited(edited));

        assertThat(run.state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);
        assertThatThrownBy(() -> workflow.advance(run, approve(Gate.SPEC, SPEC), T0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(after(workflow, run, approve(Gate.SPEC, edited)).state()).isEqualTo(RunState.PLANNING);
    }

    /** O passo é refeito, e o que ele gastou continua na conta. */
    @Test
    void interruptedStepStaysWhereItWasAndStillCosts() {
        var run = after(workflow, new Prepared(SMALL), new StepInterrupted("limite de uso", SMALL));

        assertThat(run.state()).isEqualTo(RunState.ASKING);
        assertThat(run.progress().spent().tokens()).isEqualTo(20);
        var costly = new StepInterrupted("fora do formato", new Spent(10_000, Duration.ZERO));
        assertThat(after(workflow, run, costly).state()).isEqualTo(RunState.ABORTED);
    }

    // Limite de correções

    @Test
    void escalatesWhenTheLastAllowedFixStillFails() {
        var twoFixes = new Workflow(new Limits(2, 10_000, Duration.ofHours(10)));
        var run = building(twoFixes);

        run = after(twoFixes, run, code(1), red(1, "1"), code(2), red(2, "2"), code(3));
        assertThat(run.state()).isEqualTo(RunState.VERIFYING);
        assertThat(run.progress().fixes()).isEqualTo(2);

        assertThat(after(twoFixes, run, green(3)).state()).isEqualTo(RunState.REVIEWING);
        assertThat(after(twoFixes, run, red(3, "3")).state()).isEqualTo(RunState.ESCALATED);
    }

    @Test
    void zeroFixesMeansOneSingleAttempt() {
        var noFix = new Workflow(new Limits(0, 10_000, Duration.ofHours(10)));

        assertThat(after(noFix, building(noFix), code(1), red(1, "1")).state()).isEqualTo(RunState.ESCALATED);
    }

    // Erro que se repete

    @Test
    void sameErrorEscalatesOnTheThirdTimeInARow() {
        var twice = after(workflow, building(workflow), code(1), red(1, ERROR_A), code(2), red(2, ERROR_A));
        assertThat(twice.state()).isEqualTo(RunState.FIXING);

        assertThat(after(workflow, twice, code(3), red(3, ERROR_A)).state()).isEqualTo(RunState.ESCALATED);
        assertThat(after(workflow, twice, code(3), red(3, ERROR_B)).state()).isEqualTo(RunState.FIXING);
    }

    @Test
    void twoAlternatingErrorsEscalate() {
        var aba = after(workflow, building(workflow),
                code(1), red(1, ERROR_A), code(2), red(2, ERROR_B), code(3), red(3, ERROR_A));
        assertThat(aba.state()).isEqualTo(RunState.FIXING);

        var abab = workflow.advance(after(workflow, aba, code(4)), red(4, ERROR_B), T0);
        assertThat(abab.run().state()).isEqualTo(RunState.ESCALATED);
        assertThat(abab.event().reason()).contains("alternando");
    }

    /** Só o erro B se repete: a execução ainda está mudando, e continua. */
    @Test
    void oneErrorComingBackIsNotAlternation() {
        var run = after(workflow, building(workflow), code(1), red(1, "erro C"), code(2), red(2, ERROR_B),
                code(3), red(3, ERROR_A), code(4), red(4, ERROR_B));

        assertThat(run.state()).isEqualTo(RunState.FIXING);
    }

    // Orçamento

    @Test
    void withoutTokensTheWrittenCodeIsStillVerifiedAndDelivered() {
        var tight = new Workflow(new Limits(10, 100, Duration.ofHours(10)));
        var verifying = after(tight, building(tight), new CodeWritten(artifact(1), new Spent(500, Duration.ZERO)));

        assertThat(verifying.state()).isEqualTo(RunState.VERIFYING);
        assertThat(after(tight, verifying, red(1, ERROR_A)).state()).isEqualTo(RunState.ABORTED);
        assertThat(after(tight, verifying, green(1), new Reviewed(Spent.NOTHING),
                new Reported(artifact(1), Spent.NOTHING)).state()).isEqualTo(RunState.DONE);
    }

    @Test
    void timeStopsAnyStepThatStillHasWorkAhead() {
        var hurried = new Workflow(new Limits(10, 10_000, Duration.ofMinutes(30)));
        var slow = new Spent(0, Duration.ofHours(1));
        var verifying = after(hurried, building(hurried), code(1));

        assertThat(after(hurried, verifying, new Green(artifact(1), slow)).state()).isEqualTo(RunState.ABORTED);
        var reporting = after(hurried, verifying, green(1), new Reviewed(SMALL));
        assertThat(after(hurried, reporting, new Reported(artifact(1), slow)).state()).isEqualTo(RunState.DONE);
    }

    // Garantias sobre o artefato

    @Test
    void resultsAboutAnotherVersionOfTheCodeAreRefused() {
        var verifying = after(workflow, building(workflow), code(1));
        assertThatThrownBy(() -> workflow.advance(verifying, green(2), T0)).hasMessageContaining("outra versão");
        assertThatThrownBy(() -> workflow.advance(verifying, red(2, ERROR_A), T0)).hasMessageContaining("outra versão");

        var reporting = after(workflow, verifying, green(1), new Reviewed(SMALL));
        assertThatThrownBy(() -> workflow.advance(reporting, new Reported(artifact(2), SMALL), T0))
                .hasMessageContaining("outra versão");
    }

    /** Mesmo idêntico ao que já passou, o código escrito de novo precisa de uma verificação nova. */
    @Test
    void newCodeIsNeverBornVerified() {
        var verified = Progress.NONE.built(artifact(1)).green();

        assertThat(verified.artifactVerified()).isTrue();
        assertThat(verified.built(artifact(1)).artifactVerified()).isFalse();
        assertThat(verified.fixed(artifact(1)).artifactVerified()).isFalse();
        assertThat(verified.red(ERROR_A).artifactVerified()).isFalse();
    }

    @Test
    void reportNeedsAVerifiedArtifact() {
        var progress = Progress.NONE.built(artifact(1));
        var unverified = new Run(RunId.random(), "tarefa", RunState.REPORTING, progress);

        assertThatThrownBy(() -> workflow.advance(unverified, new Reported(artifact(1), SMALL), T0))
                .hasMessageContaining("não é o que passou");
    }

    // Infraestrutura e segurança

    @ParameterizedTest
    @EnumSource
    void infrastructureFailureEndsEveryWorkingState(RunState state) {
        var failure = new InfrastructureFailed("Docker parado", SMALL);

        expect(state, failure, RunState.FAILED, EnumSet.of(RunState.NEW, RunState.ASKING, RunState.SPECIFYING,
                RunState.PLANNING, RunState.TESTGEN, RunState.BUILDING, RunState.VERIFYING, RunState.FIXING, RunState.REVIEWING, RunState.REPORTING));
    }

    @ParameterizedTest
    @EnumSource
    void securityViolationEndsEveryStateWithSandbox(RunState state) {
        var violation = new SecurityViolated("acesso à rede", SMALL);

        expect(state, violation, RunState.VIOLATION, EnumSet.of(RunState.ASKING, RunState.SPECIFYING,
                RunState.PLANNING, RunState.TESTGEN, RunState.BUILDING, RunState.VERIFYING, RunState.FIXING));
    }

    @Test
    void securityViolationWinsOverAnExhaustedBudget() {
        var violation = new SecurityViolated("acesso à rede", new Spent(1_000_000, Duration.ofDays(1)));

        assertThat(workflow.advance(building(workflow), violation, T0).run().state()).isEqualTo(RunState.VIOLATION);
    }

    /** Cada resultado só é aceito no estado em que faz sentido. */
    @ParameterizedTest
    @EnumSource
    void resultOutOfPlaceIsRefused(RunState state) {
        var progress = Progress.NONE.specified(SPEC).approved(approval(Gate.SPEC, SPEC)).planned(PLAN).built(artifact(1)).green();
        var run = new Run(RunId.random(), "tarefa", state, progress);

        var accepted = Stream.of(new Prepared(SMALL), new QuestionsReady(1, SMALL), new Answered(false),
                        new SpecWritten(SPEC, SMALL), new SpecEdited(SPEC), new StepInterrupted("limite", SMALL),
                        new Planned(PLAN, SMALL), approve(Gate.SPEC, SPEC),
                        approve(Gate.PLAN, PLAN), new Rejected("não"), new TestsWritten(SMALL), code(1), green(1),
                        red(1, ERROR_A), new Reviewed(SMALL), new Reported(artifact(1), SMALL))
                .filter(result -> isAccepted(run, result))
                .map(result -> result.getClass().getSimpleName())
                .toList();

        assertThat(accepted).containsExactlyElementsOf(switch (state) {
            case NEW -> List.of("Prepared");
            case ASKING -> List.of("QuestionsReady", "StepInterrupted");
            case AWAITING_ANSWERS -> List.of("Answered");
            case SPECIFYING -> List.of("SpecWritten", "StepInterrupted");
            case AWAITING_SPEC_APPROVAL -> List.of("SpecEdited", "Approved", "Rejected");
            case PLANNING -> List.of("SpecEdited", "Planned");
            case AWAITING_PLAN_APPROVAL -> List.of("Approved", "Rejected");
            case TESTGEN -> List.of("TestsWritten");
            case BUILDING, FIXING -> List.of("CodeWritten");
            case VERIFYING -> List.of("Green", "Red");
            case REVIEWING -> List.of("Reviewed");
            case REPORTING -> List.of("Reported");
            case DONE, ESCALATED, ABORTED, FAILED, VIOLATION -> List.of();
        });
    }

    private boolean isAccepted(Run run, StepResult result) {
        try {
            workflow.advance(run, result, T0);
            return true;
        } catch (IllegalStateException refused) {
            return false;
        }
    }

    private void expect(RunState state, StepResult result, RunState end, Set<RunState> allowed) {
        var run = new Run(RunId.random(), "tarefa", state);
        if (allowed.contains(state)) {
            assertThat(workflow.advance(run, result, T0).run().state()).isEqualTo(end);
        } else {
            assertThatThrownBy(() -> workflow.advance(run, result, T0)).isInstanceOf(IllegalStateException.class);
        }
    }

    private Run awaitingSpecApproval() {
        return after(workflow, new Prepared(SMALL), new QuestionsReady(0, SMALL), new SpecWritten(SPEC, SMALL));
    }

    private static Run building(Workflow workflow) {
        return after(workflow, new Prepared(SMALL), new QuestionsReady(0, SMALL), new SpecWritten(SPEC, SMALL),
                approve(Gate.SPEC, SPEC), new Planned(PLAN, SMALL), approve(Gate.PLAN, PLAN), new TestsWritten(SMALL));
    }

    private static Run after(Workflow workflow, StepResult... results) {
        return after(workflow, Run.start(RunId.random(), "tarefa", T0).run(), results);
    }

    private static Run after(Workflow workflow, Run start, StepResult... results) {
        var run = start;
        for (StepResult result : results) {
            run = workflow.advance(run, result, T0).run();
        }
        return run;
    }

    private static Approved approve(Gate gate, ContentHash content) {
        return new Approved(approval(gate, content));
    }

    private static Approval approval(Gate gate, ContentHash content) {
        return new Approval(gate, content, "pessoa", T0);
    }

    private static ContentHash artifact(int version) {
        return ContentHash.of("código " + version);
    }

    private static CodeWritten code(int version) {
        return new CodeWritten(artifact(version), SMALL);
    }

    private static Green green(int version) {
        return new Green(artifact(version), SMALL);
    }

    private static Red red(int version, ContentHash error) {
        return new Red(artifact(version), error, SMALL);
    }

    private static Red red(int version, String error) {
        return red(version, ContentHash.of(error));
    }
}
