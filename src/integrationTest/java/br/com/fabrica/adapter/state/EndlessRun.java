package br.com.fabrica.adapter.state;

import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.Limits;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.Spent;
import br.com.fabrica.domain.StepResult.Approved;
import br.com.fabrica.domain.StepResult.Planned;
import br.com.fabrica.domain.StepResult.Prepared;
import br.com.fabrica.domain.StepResult.QuestionsReady;
import br.com.fabrica.domain.StepResult.Rejected;
import br.com.fabrica.domain.StepResult.SpecWritten;
import br.com.fabrica.domain.Workflow;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Programa que o teste de queda mata: avança uma execução sem parar, com planos recusados um atrás do
 * outro, e escreve quantos passos já gravou.
 */
final class EndlessRun {

    /** Começo das linhas do contador: na mesma saída também vem o log do Flyway. */
    static final String SAVED = "gravado ";
    private static final Workflow WORKFLOW = new Workflow(new Limits(3, Long.MAX_VALUE, Duration.ofDays(365)));
    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");
    private static final Spent SPENT = new Spent(1, Duration.ofSeconds(1));

    private EndlessRun() {
    }

    public static void main(String[] args) {
        var state = SqliteState.open(Path.of(args[0]));
        var id = new RunId(UUID.fromString(args[1]));
        // Na segunda vez, continua a execução que a queda interrompeu.
        Run run = state.find(id).orElseGet(() -> {
            var created = Run.start(id, "tarefa", T0);
            state.save(created);
            return created.run();
        });
        for (int step = 1; true; step++) {
            var spec = ContentHash.of("spec");
            var result = switch (run.state()) {
                case NEW -> new Prepared(SPENT);
                case ASKING -> new QuestionsReady(0, SPENT);
                case SPECIFYING -> new SpecWritten(spec, SPENT);
                case PLANNING -> new Planned(ContentHash.of("plano " + step), SPENT);
                case AWAITING_SPEC_APPROVAL -> new Approved(new Approval(Gate.SPEC, spec, "pessoa", T0));
                default -> new Rejected("de novo");
            };
            var transition = WORKFLOW.advance(run, result, T0);
            state.save(transition);
            run = transition.run();
            System.out.println(SAVED + step);
        }
    }

    static List<String> command(Path file, RunId id) {
        return List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"),
                EndlessRun.class.getName(), file.toString(), id.toString());
    }
}
