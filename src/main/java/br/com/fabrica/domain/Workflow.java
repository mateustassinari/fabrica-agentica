package br.com.fabrica.domain;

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
import java.time.Instant;

/**
 * Decide o próximo passo de uma execução (ADRs 2, 6, 15 e 16). Recebe onde ela está e como o passo terminou,
 * e devolve a transição. Não chama modelo, não lê arquivo e não olha o relógio: a mesma entrada dá
 * sempre a mesma saída.
 *
 * <p>Um resultado que não combina com o estado é erro de quem chamou, e vira exceção: aceitar calado
 * deixaria a execução pular uma etapa.
 */
public final class Workflow {

    private final Limits limits;

    public Workflow(Limits limits) {
        this.limits = limits;
    }

    public Transition advance(Run run, StepResult result, Instant at) {
        var step = new Step(run, run.progress().charge(result.spent()), at);

        // Segurança e infraestrutura vêm antes do orçamento: são o motivo mais grave da parada.
        if (result instanceof SecurityViolated violated) {
            return step.to(RunState.VIOLATION, step.progress, violated.reason());
        }
        if (result instanceof InfrastructureFailed failed) {
            return step.to(RunState.FAILED, step.progress, failed.reason());
        }
        var decided = decide(step, result);
        var next = decided.run().state();
        var spent = step.progress.spent();
        if (!next.isTerminal() && spent.time().compareTo(limits.maxTime()) > 0) {
            return step.to(RunState.ABORTED, decided.run().progress(),
                    "tempo esgotado: " + spent.time() + " de " + limits.maxTime());
        }
        // Verificar não gasta tokens: código já escrito é verificado e, se estiver verde, entregue.
        if (next.usesModel() && spent.tokens() >= limits.maxTokens()) {
            return step.to(RunState.ABORTED, decided.run().progress(),
                    "tokens esgotados: " + spent.tokens() + " de " + limits.maxTokens());
        }
        return decided;
    }

    /** O próximo passo, sem olhar ainda o orçamento. */
    private Transition decide(Step step, StepResult result) {
        var progress = step.progress;
        return switch (result) {
            case Prepared ignored -> {
                step.mustBeIn(RunState.NEW);
                yield step.to(RunState.ASKING, progress, "pedido recebido");
            }
            case QuestionsReady ready -> {
                step.mustBeIn(RunState.ASKING);
                yield ready.questions() == 0
                        ? step.to(RunState.SPECIFYING, progress, "nenhuma pergunta")
                        : step.to(RunState.AWAITING_ANSWERS, progress, ready.questions() + " perguntas prontas");
            }
            case Answered answered -> {
                step.mustBeIn(RunState.AWAITING_ANSWERS);
                yield step.to(answered.mayAskAgain() ? RunState.ASKING : RunState.SPECIFYING, progress,
                        "perguntas respondidas");
            }
            case SpecWritten written -> {
                step.mustBeIn(RunState.SPECIFYING);
                yield step.to(RunState.AWAITING_SPEC_APPROVAL, progress.specified(written.spec()), "spec escrita");
            }
            case SpecEdited edited -> {
                step.mustBeIn(RunState.AWAITING_SPEC_APPROVAL, RunState.PLANNING);
                yield step.to(RunState.AWAITING_SPEC_APPROVAL, progress.specified(edited.spec()),
                        "spec alterada pela pessoa");
            }
            case StepInterrupted interrupted -> {
                step.mustBeIn(RunState.ASKING, RunState.SPECIFYING);
                yield step.to(step.run.state(), progress, "interrompido: " + interrupted.reason());
            }
            case Planned planned -> {
                step.mustBeIn(RunState.PLANNING);
                if (!progress.specApproved()) {
                    throw new IllegalStateException("O plano não pode seguir sem a spec aprovada");
                }
                yield step.to(RunState.AWAITING_PLAN_APPROVAL, progress.planned(planned.plan()), "plano pronto");
            }
            case Approved approved -> approve(step, approved.approval());
            case Rejected rejected -> reject(step, rejected.comment());
            case TestsWritten ignored -> {
                step.mustBeIn(RunState.TESTGEN);
                yield step.to(RunState.BUILDING, progress, "testes de aceite prontos");
            }
            case CodeWritten written -> {
                step.mustBeIn(RunState.BUILDING, RunState.FIXING);
                yield step.run.state() == RunState.BUILDING
                        ? step.to(RunState.VERIFYING, progress.built(written.artifact()), "código escrito")
                        : step.to(RunState.VERIFYING, progress.fixed(written.artifact()),
                                "correção " + (progress.fixes() + 1) + " de " + limits.maxFixes());
            }
            case Green green -> {
                step.mustBeIn(RunState.VERIFYING);
                step.mustBeCurrentArtifact(green.artifact());
                yield step.to(RunState.REVIEWING, progress.green(), "verificação verde");
            }
            case Red red -> {
                step.mustBeIn(RunState.VERIFYING);
                step.mustBeCurrentArtifact(red.artifact());
                yield afterRed(step, progress.red(red.error()));
            }
            case Reviewed ignored -> {
                step.mustBeIn(RunState.REVIEWING);
                yield step.to(RunState.REPORTING, progress, "revisão concluída");
            }
            case Reported reported -> {
                step.mustBeIn(RunState.REPORTING);
                step.mustBeCurrentArtifact(reported.artifact());
                if (!progress.artifactVerified()) {
                    throw new IllegalStateException("O código do relatório não é o que passou na verificação");
                }
                yield step.to(RunState.DONE, progress, "relatório guardado");
            }
            case InfrastructureFailed ignored -> throw new IllegalStateException("Já tratado em advance");
            case SecurityViolated ignored -> throw new IllegalStateException("Já tratado em advance");
        };
    }

    private static Transition approve(Step step, Approval approval) {
        step.mustBeIn(approval.gate() == Gate.SPEC
                ? RunState.AWAITING_SPEC_APPROVAL : RunState.AWAITING_PLAN_APPROVAL);
        var next = step.progress.approved(approval);
        boolean current = approval.gate() == Gate.SPEC ? next.specApproved() : next.planApproved();
        if (!current) {
            throw new IllegalArgumentException("A aprovação é de outra versão do conteúdo (F8)");
        }
        if (approval.gate() == Gate.SPEC) {
            return step.to(RunState.PLANNING, next, "spec aprovada por " + approval.approver());
        }
        if (!next.specApproved()) {
            throw new IllegalStateException("O plano não pode seguir sem a spec aprovada");
        }
        return step.to(RunState.TESTGEN, next, "plano aprovado por " + approval.approver());
    }

    /** Recusar o plano não desfaz a aprovação da spec: ela vale enquanto o conteúdo for o mesmo. */
    private static Transition reject(Step step, String comment) {
        step.mustBeIn(RunState.AWAITING_SPEC_APPROVAL, RunState.AWAITING_PLAN_APPROVAL);
        return step.run.state() == RunState.AWAITING_SPEC_APPROVAL
                ? step.to(RunState.SPECIFYING, step.progress.specRejected(), "spec recusada: " + comment)
                : step.to(RunState.PLANNING, step.progress, "plano recusado: " + comment);
    }

    private Transition afterRed(Step step, Progress progress) {
        if (progress.stuckOnSameError()) {
            return step.to(RunState.ESCALATED, progress, "o mesmo erro apareceu 3 vezes seguidas");
        }
        if (progress.alternatingBetweenTwoErrors()) {
            return step.to(RunState.ESCALATED, progress, "dois erros estão se alternando");
        }
        if (progress.fixes() >= limits.maxFixes()) {
            return step.to(RunState.ESCALATED, progress, "limite de " + limits.maxFixes() + " correções atingido");
        }
        return step.to(RunState.FIXING, progress, "verificação vermelha");
    }

    /** O passo que acabou: a execução, o progresso com o gasto já somado e a hora. */
    private record Step(Run run, Progress progress, Instant at) {

        Transition to(RunState next, Progress newProgress, String reason) {
            return run.moveTo(next, newProgress, reason, at);
        }

        void mustBeIn(RunState... expected) {
            for (RunState state : expected) {
                if (run.state() == state) {
                    return;
                }
            }
            throw new IllegalStateException("Resultado não combina com o estado " + run.state());
        }

        void mustBeCurrentArtifact(ContentHash artifact) {
            if (!artifact.equals(progress.artifact())) {
                throw new IllegalArgumentException("O resultado é de outra versão do código");
            }
        }
    }
}
