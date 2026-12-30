package br.com.fabrica.application;

import br.com.fabrica.application.port.BuildPort.BuildRun;
import br.com.fabrica.domain.ContentHash;
import java.time.Duration;
import java.util.List;

/**
 * O que o Verificador concluiu sobre uma mudança (ADR 11).
 *
 * @param artifact a mudança verificada: o resultado vale para ela e para nenhuma outra
 * @param reasons por que não foi aprovada; vazia quando foi
 * @param builds os builds que rodaram, em ordem, inclusive os repetidos
 */
public record Verification(Verdict verdict, ContentHash artifact, List<String> reasons, List<Build> builds,
        Duration took) {

    public Verification {
        reasons = List.copyOf(reasons);
        builds = List.copyOf(builds);
        if ((verdict == Verdict.APPROVED) != reasons.isEmpty()) {
            throw new IllegalArgumentException("Só o que foi aprovado fica sem motivo: " + verdict + ", " + reasons);
        }
    }

    public enum Verdict {
        APPROVED,
        REJECTED,
        /** A máquina falhou, ou a mudança não pôde ser reproduzida. Não diz nada sobre o código. */
        INCONCLUSIVE
    }

    /** O que foi montado na cópia limpa. */
    public enum Scope {
        /** A mudança inteira, como o agente entregou. */
        DELIVERED,
        /** O código novo com os testes que já existiam, do jeito que eram. */
        ORIGINAL_TESTS
    }

    public record Build(Scope scope, BuildRun run) {
    }
}
