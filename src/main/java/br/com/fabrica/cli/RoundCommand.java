package br.com.fabrica.cli;

import br.com.fabrica.application.Round;
import br.com.fabrica.application.SoloTask;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.RoundArchive;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Duration;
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

/** {@code fabrica round}: o agente sozinho faz a mesma tarefa várias vezes, e cada entrega ganha uma nota. */
@Component
@Command(
        name = "round",
        mixinStandardHelpOptions = true,
        description = "Repete uma tarefa, sempre do zero, e confere cada entrega com o Verificador e com testes que o "
                + "agente não vê. O mesmo comando continua uma rodada parada no meio. Sai com 0 se a rodada terminou "
                + "e 3 se parou antes.")
public class RoundCommand implements Callable<Integer> {

    private final ObjectProvider<Round> round;

    @Spec
    private @Nullable CommandSpec commandSpec;

    @Option(names = "--target", required = true, description = "Arquivo do alvo, em config/targets")
    private @Nullable Path target;

    @Option(names = "--task", required = true, description = "Arquivo da tarefa, com a spec e os testes escondidos")
    private @Nullable Path taskFile;

    @Option(names = "--times", required = true, description = "Quantas tentativas avaliadas a rodada precisa ter")
    private int times;

    @Option(names = "--repo", defaultValue = ".", description = "Repositório do alvo (padrão: ${DEFAULT-VALUE})")
    private String repository = ".";

    @Option(names = "--model", defaultValue = "claude-sonnet-5-5", description = "Modelo (padrão: ${DEFAULT-VALUE})")
    private String model = "claude-sonnet-5-5";

    @Option(names = "--timeout-minutes", defaultValue = "60",
            description = "Tempo máximo do agente em cada tentativa (padrão: ${DEFAULT-VALUE})")
    private int timeoutMinutes = 60;

    @Option(names = "--max-returns", defaultValue = "3",
            description = "Quantas vezes um teste vermelho manda o agente de volta (padrão: ${DEFAULT-VALUE})")
    private int maxReturns = 3;

    @Option(names = "--check-timeout-minutes", defaultValue = "10",
            description = "Tempo máximo de cada verificação automática (padrão: ${DEFAULT-VALUE})")
    private int checkTimeoutMinutes = 10;

    @Option(names = "--verify-timeout-minutes", defaultValue = "30",
            description = "Tempo máximo de cada build do Verificador (padrão: ${DEFAULT-VALUE})")
    private int verifyTimeoutMinutes = 30;

    public RoundCommand(ObjectProvider<Round> round) {
        this.round = round;
    }

    @Override
    public Integer call() throws IOException {
        TargetProfile profile = TargetProfile.load(Objects.requireNonNull(target, "obrigatório no picocli"));
        TaskFile task = TaskFile.load(Objects.requireNonNull(taskFile, "obrigatório no picocli"));
        var checks = new AgentPort.Checks(profile.afterEdit(), profile.beforeFinish(), maxReturns,
                Duration.ofMinutes(checkTimeoutMinutes));
        var work = new SoloTask.Request(new RepoPort.Source(repository, task.revision(), profile.directory()),
                task.spec(), profile.protectedPaths(), profile.commands(), checks, model,
                Duration.ofMinutes(timeoutMinutes));
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        int cases = task.hidden().cases();
        out.printf("Tarefa %s, modelo %s, %d tentativas. Cada uma leva alguns minutos%n", task.name(), model, times);
        out.flush();

        Round.Outcome outcome = round.getObject().run(new Round.Request(task.name(), work, profile.tests(),
                profile.verify(), task.hidden(), times, Duration.ofMinutes(verifyTimeoutMinutes)),
                attempt -> Scoreboard.print(out, attempt, cases));

        out.println();
        Scoreboard.print(out, List.of(new RoundArchive.Saved(outcome.settings(), outcome.attempts())));
        if (!outcome.complete()) {
            out.printf("Parou antes do fim: %s. Rode o mesmo comando para continuar%n", outcome.stopped());
            out.flush();
        }
        return outcome.complete() ? 0 : 3;
    }
}
