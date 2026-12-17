package br.com.fabrica.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Onde uma execução está no fluxo (ADR 2).
 *
 * <p>{@link #next()} diz para onde cada estado pode ir. As condições para escolher um dos caminhos
 * ficam em {@link Workflow}.
 */
public enum RunState {
    NEW,
    PLANNING,
    AWAITING_SPEC_APPROVAL,
    AWAITING_PLAN_APPROVAL,
    TESTGEN,
    BUILDING,
    VERIFYING,
    FIXING,
    REVIEWING,
    REPORTING,
    /** Verificação verde sobre o artefato final. */
    DONE,
    /** A fábrica desistiu e passou o caso para uma pessoa. */
    ESCALATED,
    /** O orçamento de tokens ou de tempo acabou. */
    ABORTED,
    /** Problema de infraestrutura, não da tarefa. */
    FAILED,
    /** Uma regra de segurança foi violada. */
    VIOLATION;

    /** Os estados que podem vir depois deste. */
    public Set<RunState> next() {
        return switch (this) {
            case NEW -> EnumSet.of(PLANNING, ABORTED, FAILED);
            // Direto para a aprovação do plano quando a spec não mudou e já está aprovada.
            case PLANNING -> EnumSet.of(AWAITING_SPEC_APPROVAL, AWAITING_PLAN_APPROVAL, ABORTED, FAILED, VIOLATION);
            case AWAITING_SPEC_APPROVAL -> EnumSet.of(AWAITING_PLAN_APPROVAL, PLANNING, ABORTED);
            case AWAITING_PLAN_APPROVAL -> EnumSet.of(TESTGEN, PLANNING, ABORTED);
            case TESTGEN -> EnumSet.of(BUILDING, ABORTED, FAILED, VIOLATION);
            case BUILDING, FIXING -> EnumSet.of(VERIFYING, ABORTED, FAILED, VIOLATION);
            case VERIFYING -> EnumSet.of(REVIEWING, FIXING, ESCALATED, ABORTED, FAILED, VIOLATION);
            case REVIEWING -> EnumSet.of(REPORTING, ABORTED, FAILED);
            case REPORTING -> EnumSet.of(DONE, ABORTED, FAILED);
            case DONE, ESCALATED, ABORTED, FAILED, VIOLATION -> EnumSet.noneOf(RunState.class);
        };
    }

    public boolean isTerminal() {
        return next().isEmpty();
    }

    /** Estados em que um papel usa o modelo: sem tokens, a execução não entra neles. */
    boolean usesModel() {
        return switch (this) {
            case PLANNING, TESTGEN, BUILDING, FIXING -> true;
            default -> false;
        };
    }
}
