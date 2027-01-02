package br.com.fabrica.cli;

import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Run;
import java.io.PrintWriter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/** {@code fabrica runs}: as execuções guardadas e o que cada uma espera. */
@Component
@Command(
        name = "runs",
        mixinStandardHelpOptions = true,
        description = "Lista as execuções em andamento, da mais nova à mais antiga, e o que cada uma espera.")
public class RunsCommand implements Callable<Integer> {

    private static final int MAX_TASK = 60;

    private final ObjectProvider<StatePort> state;

    @Spec
    private @Nullable CommandSpec commandSpec;

    @Option(names = "--all", description = "Mostra também as que já terminaram")
    private boolean all;

    public RunsCommand(ObjectProvider<StatePort> state) {
        this.state = state;
    }

    @Override
    public Integer call() {
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        List<Run> runs = state.getObject().all().stream().filter(run -> all || !run.state().isTerminal()).toList();
        out.println(runs.isEmpty() ? "Nenhuma execução" + (all ? "" : " em andamento") : runs.size() + " execução(ões):");
        runs.forEach(run -> out.println("  " + line(run)));
        out.flush();
        return 0;
    }

    static String line(Run run) {
        String task = run.task().replace('\n', ' ');
        return "%s  %s  \"%s\"".formatted(RunLabels.shortId(run.id()), RunLabels.of(run.state()),
                task.length() <= MAX_TASK ? task : task.substring(0, MAX_TASK) + "…");
    }
}
