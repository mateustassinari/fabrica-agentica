package br.com.fabrica.domain;

import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * O que já aconteceu em uma execução: o suficiente para decidir o próximo passo depois de uma queda.
 *
 * @param spec a versão atual da spec
 * @param plan a versão atual do plano
 * @param specApproval a última aprovação da spec; vale só para o conteúdo aprovado e some em uma recusa
 * @param planApproval a aprovação do plano; some a cada plano novo
 * @param artifact a versão atual do código
 * @param verified a versão do código que passou na verificação
 * @param fixes correções já feitas
 * @param errors o erro de cada verificação vermelha, em ordem
 * @param spent tokens e tempo gastos até aqui
 */
public record Progress(
        @Nullable ContentHash spec,
        @Nullable ContentHash plan,
        @Nullable Approval specApproval,
        @Nullable Approval planApproval,
        @Nullable ContentHash artifact,
        @Nullable ContentHash verified,
        int fixes,
        List<ContentHash> errors,
        Spent spent) {

    static final Progress NONE = new Progress(null, null, null, null, null, null, 0, List.of(), Spent.NOTHING);

    public Progress {
        errors = List.copyOf(errors);
    }

    /** A spec atual está aprovada por uma pessoa, no conteúdo exato (F8). */
    public boolean specApproved() {
        return specApproval != null && spec != null && specApproval.covers(spec);
    }

    public boolean planApproved() {
        return planApproval != null && plan != null && planApproval.covers(plan);
    }

    /** O código atual é exatamente o que passou na verificação. */
    public boolean artifactVerified() {
        return artifact != null && artifact.equals(verified);
    }

    Progress charge(Spent more) {
        return new Progress(spec, plan, specApproval, planApproval, artifact, verified, fixes, errors, spent.plus(more));
    }

    /** Spec nova, escrita pelo Planner ou editada pela pessoa: aprovações e plano da anterior não valem mais. */
    Progress specified(ContentHash newSpec) {
        return new Progress(newSpec, null, null, null, artifact, verified, fixes, errors, spent);
    }

    /** Plano novo, para a mesma spec. */
    Progress planned(ContentHash newPlan) {
        return new Progress(spec, newPlan, specApproval, null, artifact, verified, fixes, errors, spent);
    }

    Progress approved(Approval approval) {
        return switch (approval.gate()) {
            case SPEC -> new Progress(
                    spec, plan, approval, planApproval, artifact, verified, fixes, errors, spent);
            case PLAN -> new Progress(
                    spec, plan, specApproval, approval, artifact, verified, fixes, errors, spent);
        };
    }

    /** Depois de uma recusa, a pessoa aprova de novo, mesmo que o Planner volte a uma versão já aprovada. */
    Progress specRejected() {
        return new Progress(spec, plan, null, null, artifact, verified, fixes, errors, spent);
    }

    /** Código novo: o que estava verificado deixa de valer. */
    Progress built(ContentHash newArtifact) {
        return new Progress(spec, plan, specApproval, planApproval, newArtifact, null, fixes, errors, spent);
    }

    Progress fixed(ContentHash newArtifact) {
        return new Progress(spec, plan, specApproval, planApproval, newArtifact, null, fixes + 1, errors, spent);
    }

    Progress green() {
        return new Progress(spec, plan, specApproval, planApproval, artifact, artifact, fixes, errors, spent);
    }

    Progress red(ContentHash error) {
        var all = Stream.concat(errors.stream(), Stream.of(error)).toList();
        return new Progress(spec, plan, specApproval, planApproval, artifact, null, fixes, all, spent);
    }

    /** O mesmo erro três vezes seguidas: duas correções não mudaram nada. */
    boolean stuckOnSameError() {
        int n = errors.size();
        return n >= 3 && errors.get(n - 1).equals(errors.get(n - 2)) && errors.get(n - 2).equals(errors.get(n - 3));
    }

    /** Dois erros que se alternam (A, B, A, B): cada correção desfaz a anterior. */
    boolean alternatingBetweenTwoErrors() {
        int n = errors.size();
        return n >= 4
                && errors.get(n - 1).equals(errors.get(n - 3))
                && errors.get(n - 2).equals(errors.get(n - 4));
    }
}
