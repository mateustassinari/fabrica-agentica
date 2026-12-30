package br.com.fabrica.domain;

/** Os papéis que usam o modelo. O Verificador não está aqui porque não é um modelo. */
public enum Role {
    /** O agente sozinho, que faz a tarefa inteira: o outro lado da comparação do experimento. */
    SOLO,
    PLANNER,
    TESTER,
    BUILDER,
    FIXER
}
