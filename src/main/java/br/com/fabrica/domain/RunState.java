package br.com.fabrica.domain;

/** Onde uma execução está no fluxo (ADR 2). */
public enum RunState {
    NEW(false),
    PLANNING(false),
    AWAITING_SPEC_APPROVAL(false),
    AWAITING_PLAN_APPROVAL(false),
    TESTGEN(false),
    BUILDING(false),
    VERIFYING(false),
    FIXING(false),
    REVIEWING(false),
    REPORTING(false),
    /** Verificação verde sobre o artefato final. */
    DONE(true),
    /** A fábrica desistiu e passou o caso para uma pessoa. */
    ESCALATED(true),
    /** O orçamento acabou. */
    ABORTED(true),
    /** Problema de infraestrutura, não da tarefa. */
    FAILED(true),
    /** Uma regra de segurança foi violada. */
    VIOLATION(true);

    private final boolean terminal;

    RunState(boolean terminal) {
        this.terminal = terminal;
    }

    public boolean isTerminal() {
        return terminal;
    }
}
