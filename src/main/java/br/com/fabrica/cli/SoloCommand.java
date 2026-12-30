package br.com.fabrica.cli;

import br.com.fabrica.application.SoloTask;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/** {@code fabrica solo}: um agente sozinho implementa uma spec, com verificações automáticas. */
@Component
@Command(
        name = "solo",
        mixinStandardHelpOptions = true,
        description = "Copia o alvo e entrega a spec a um agente sozinho. O projeto é compilado a cada arquivo, e os "
                + "testes rápidos rodam quando ele tenta terminar. Depois, o Verificador roda o build completo em uma "
                + "cópia limpa. Sai com 0 se aprovado, 1 se reprovado e 3 se não deu para verificar.")
public class SoloCommand implements Callable<Integer> {

    private final ObjectProvider<SoloTask> soloTask;
    private final VerificationStep verification;

    @Spec
    private @Nullable CommandSpec commandSpec;

    @Option(names = "--target", required = true, description = "Arquivo do alvo, em config/targets")
    private @Nullable Path target;

    @Option(names = "--repo", defaultValue = ".", description = "Repositório do alvo (padrão: ${DEFAULT-VALUE})")
    private String repository = ".";

    @Option(names = "--revision", required = true, description = "Tag, branch ou commit de partida")
    private @Nullable String revision;

    @Option(names = "--spec", required = true, description = "Arquivo da spec")
    private @Nullable Path specFile;

    @Option(names = "--model", defaultValue = "claude-sonnet-5-5", description = "Modelo (padrão: ${DEFAULT-VALUE})")
    private String model = "claude-sonnet-5-5";

    @Option(names = "--timeout-minutes", defaultValue = "60", description = "Tempo máximo (padrão: ${DEFAULT-VALUE})")
    private int timeoutMinutes = 60;

    @Option(names = "--max-returns", defaultValue = "3",
            description = "Quantas vezes um teste vermelho manda o agente de volta (padrão: ${DEFAULT-VALUE})")
    private int maxReturns = 3;

    @Option(names = "--check-timeout-minutes", defaultValue = "10",
            description = "Tempo máximo de cada verificação (padrão: ${DEFAULT-VALUE})")
    private int checkTimeoutMinutes = 10;

    @Option(names = "--verify-timeout-minutes", defaultValue = "30",
            description = "Tempo máximo de cada build do Verificador (padrão: ${DEFAULT-VALUE})")
    private int verifyTimeoutMinutes = 30;

    public SoloCommand(ObjectProvider<SoloTask> soloTask, VerificationStep verification) {
        this.soloTask = soloTask;
        this.verification = verification;
    }

    @Override
    public Integer call() throws IOException {
        TargetProfile profile = TargetProfile.load(Objects.requireNonNull(target, "obrigatório no picocli"));
        String spec = Files.readString(Objects.requireNonNull(specFile, "obrigatório no picocli"));
        var source = new RepoPort.Source(repository, Objects.requireNonNull(revision, "obrigatório no picocli"),
                profile.directory());
        var checks = new AgentPort.Checks(profile.afterEdit(), profile.beforeFinish(), maxReturns,
                Duration.ofMinutes(checkTimeoutMinutes));

        var outcome = soloTask.getObject().run(new SoloTask.Request(source, spec, profile.protectedPaths(),
                profile.commands(), checks, model, Duration.ofMinutes(timeoutMinutes)));

        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        out.printf("Spec: %s%n", specFile);
        TrialReport.print(out, outcome.trial(), outcome.record());
        if (outcome.trial().result().outcome() != AgentPort.Outcome.COMPLETED) {
            out.printf("Sem verificação: o agente não terminou o trabalho%n");
            out.flush();
            return 1;
        }
        return verification.run(out, profile, source, outcome.trial().diff().patch(), outcome.record(),
                Duration.ofMinutes(verifyTimeoutMinutes));
    }
}
