package br.com.fabrica.domain;

/** Como terminou o passo em que a execução estava. É só o que o {@link Workflow} usa para decidir. */
public sealed interface StepResult {

    Spent spent();

    /** A pasta de trabalho está pronta, e a execução pode começar. */
    record Prepared(Spent spent) implements StepResult {
    }

    /** O Planner escreveu a spec e o plano. */
    record Planned(ContentHash spec, ContentHash plan, Spent spent) implements StepResult {
    }

    /** Uma pessoa aprovou a spec ou o plano. */
    record Approved(Approval approval) implements StepResult {
        @Override
        public Spent spent() {
            return Spent.NOTHING;
        }
    }

    /** Uma pessoa recusou. O comentário volta para o Planner. */
    record Rejected(String comment) implements StepResult {
        public Rejected {
            if (comment.isBlank()) {
                throw new IllegalArgumentException("A recusa precisa de um comentário: é o que o Planner usa para refazer");
            }
        }

        @Override
        public Spent spent() {
            return Spent.NOTHING;
        }
    }

    /** O Tester escreveu os testes de aceite. */
    record TestsWritten(Spent spent) implements StepResult {
    }

    /** O Builder ou o Fixer entregou uma versão do código. */
    record CodeWritten(ContentHash artifact, Spent spent) implements StepResult {
    }

    /** O Verificador aprovou esta versão do código. */
    record Green(ContentHash artifact, Spent spent) implements StepResult {
    }

    /**
     * O Verificador recusou esta versão do código.
     *
     * @param error identifica o erro, para saber se ele se repete
     */
    record Red(ContentHash artifact, ContentHash error, Spent spent) implements StepResult {
    }

    /** O Revisor terminou. Ele só comenta: não altera o código. */
    record Reviewed(Spent spent) implements StepResult {
    }

    /** O diff e o relatório desta versão do código foram guardados. */
    record Reported(ContentHash artifact, Spent spent) implements StepResult {
    }

    /** Docker, Git ou a API do modelo não funcionou, mesmo depois das novas tentativas do passo. */
    record InfrastructureFailed(String reason, Spent spent) implements StepResult {
    }

    /** Acesso à rede ou a credenciais, ou caminho protegido alterado apesar do bloqueio. */
    record SecurityViolated(String reason, Spent spent) implements StepResult {
    }
}
