package br.com.fabrica.domain;

/** Como terminou o passo em que a execução estava. É só o que o {@link Workflow} usa para decidir. */
public sealed interface StepResult {

    Spent spent();

    /** A pasta de trabalho está pronta, e a execução pode começar. */
    record Prepared(Spent spent) implements StepResult {
    }

    /** O Planner leu o projeto e guardou as perguntas; pode não haver nenhuma. */
    record QuestionsReady(int questions, Spent spent) implements StepResult {
    }

    /**
     * A pessoa respondeu a todas as perguntas, nem que seja com "não sei".
     *
     * @param mayAskAgain o Planner ainda pode perguntar sobre o que as respostas abriram
     */
    record Answered(boolean mayAskAgain) implements StepResult {
        @Override
        public Spent spent() {
            return Spent.NOTHING;
        }
    }

    /** O Planner escreveu a spec. */
    record SpecWritten(ContentHash spec, Spent spent) implements StepResult {
    }

    /** A pessoa mudou o texto da spec. O que valia para a versão anterior deixa de valer. */
    record SpecEdited(ContentHash spec) implements StepResult {
        @Override
        public Spent spent() {
            return Spent.NOTHING;
        }
    }

    /** O Planner escreveu o plano técnico da spec aprovada. */
    record Planned(ContentHash plan, Spent spent) implements StepResult {
    }

    /**
     * O passo não deu certo, mas nada se perdeu, e uma pessoa pode mandar refazê-lo: o limite de uso da
     * conta acabou, por exemplo. Só existe antes da aprovação da spec, em que há uma pessoa por perto.
     */
    record StepInterrupted(String reason, Spent spent) implements StepResult {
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
