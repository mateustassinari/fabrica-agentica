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
    /** O Planner lê o projeto e prepara as perguntas (ADR 15). */
    ASKING,
    AWAITING_ANSWERS,
    /** O Planner escreve a spec, ou a reescreve depois de uma recusa. */
    SPECIFYING,
    AWAITING_SPEC_APPROVAL,
    /** A spec está aprovada, e falta o plano técnico. */
    PLANNING,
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
            case NEW -> EnumSet.of(ASKING, ABORTED, FAILED);
            // Ficar no mesmo estado: o passo foi interrompido e pode ser refeito, sem perder o que foi gasto.
            case ASKING -> EnumSet.of(ASKING, AWAITING_ANSWERS, SPECIFYING, ABORTED, FAILED, VIOLATION);
            // De volta a ASKING quando as respostas podem ter aberto outra dúvida (ADR 16).
            case AWAITING_ANSWERS -> EnumSet.of(ASKING, SPECIFYING, ABORTED);
            case SPECIFYING -> EnumSet.of(SPECIFYING, AWAITING_SPEC_APPROVAL, ABORTED, FAILED, VIOLATION);
            // Ficar no mesmo estado: a pessoa editou a spec, e a versão a aprovar é outra.
            case AWAITING_SPEC_APPROVAL -> EnumSet.of(AWAITING_SPEC_APPROVAL, PLANNING, SPECIFYING, ABORTED);
            // De volta à aprovação da spec quando ela muda depois de aprovada.
            case PLANNING -> EnumSet.of(AWAITING_SPEC_APPROVAL, AWAITING_PLAN_APPROVAL, ABORTED, FAILED, VIOLATION);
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
            case ASKING, SPECIFYING, PLANNING, TESTGEN, BUILDING, FIXING -> true;
            default -> false;
        };
    }
}
