package br.com.fabrica.cli;

import br.com.fabrica.application.Trial;
import br.com.fabrica.application.TryTask;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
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

/** {@code fabrica try}: o Builder trabalha uma vez em uma cópia isolada, e o resultado fica registrado. */
@Component
@Command(
        name = "try",
        mixinStandardHelpOptions = true,
        description = "Copia o alvo, pede a tarefa ao Builder uma vez e mostra o que mudou e quanto custou. "
                + "Sem spec aprovada, sem Verificador e sem correção: só para ver as peças funcionando.")
public class TryCommand implements Callable<Integer> {

    private final ObjectProvider<TryTask> tryTask;

    @Spec
    private @Nullable CommandSpec spec;

    @Option(names = "--repo", defaultValue = ".", description = "Repositório do alvo (padrão: ${DEFAULT-VALUE})")
    private String repository = ".";

    @Option(names = "--revision", required = true, description = "Tag, branch ou commit de partida")
    private String revision = "";

    @Option(names = "--directory", description = "Pasta do alvo dentro do repositório")
    private @Nullable String directory;

    @Option(names = "--task", required = true, description = "O que o Builder deve fazer")
    private String task = "";

    @Option(names = "--protected", description = "Arquivo com os caminhos que o agente não pode alterar")
    private @Nullable Path protectedFile;

    @Option(names = "--model", defaultValue = "claude-sonnet-5-5", description = "Modelo (padrão: ${DEFAULT-VALUE})")
    private String model = "claude-sonnet-5-5";

    @Option(names = "--timeout-minutes", defaultValue = "20", description = "Tempo máximo (padrão: ${DEFAULT-VALUE})")
    private int timeoutMinutes = 20;

    public TryCommand(ObjectProvider<TryTask> tryTask) {
        this.tryTask = tryTask;
    }

    @Override
    public Integer call() throws IOException {
        var source = new RepoPort.Source(repository, revision, directory == null ? null : new WorkspacePath(directory));
        var protectedPaths = protectedFile == null
                ? ProtectedPaths.of(List.of())
                : ProtectedPaths.parse(Files.readString(protectedFile));
        var outcome = tryTask.getObject().run(new TryTask.Request(source, task, protectedPaths, model,
                Duration.ofMinutes(timeoutMinutes)));
        print(outcome.trial(), outcome.record());
        boolean ok = outcome.trial().result().outcome() == AgentPort.Outcome.COMPLETED
                && outcome.trial().protectedTouched().isEmpty();
        return ok ? 0 : 1;
    }

    private void print(Trial trial, Path record) {
        PrintWriter out = Objects.requireNonNull(spec, "o picocli injeta o spec").commandLine().getOut();
        AgentPort.Result result = trial.result();
        AgentPort.Usage usage = result.usage();
        out.printf("Resultado: %s%n", result.outcome());
        if (!result.failure().isEmpty()) {
            out.printf("Motivo: %s%n", result.failure());
        }
        out.printf("Agente: Claude Code %s, modelo %s, %d turnos, %d s%n", result.agentVersion(), result.model(),
                result.turns(), trial.took().toSeconds());
        out.printf("Tokens: %d (entrada %d, cache gravado %d, cache lido %d, saída %d)%n", usage.totalTokens(),
                usage.inputTokens(), usage.cacheWriteTokens(), usage.cacheReadTokens(), usage.outputTokens());
        out.printf("Custo pela tabela da API: US$ %s%n", usage.costUsd().toPlainString());
        out.printf("Arquivos alterados (%d):%n", trial.diff().changedFiles().size());
        trial.diff().changedFiles().forEach(file -> out.printf("  %s%n", file));
        if (!trial.protectedTouched().isEmpty()) {
            out.printf("ATENÇÃO, caminhos protegidos alterados: %s%n", trial.protectedTouched());
        }
        out.printf("Pasta de trabalho: %s%n", trial.workspace());
        out.printf("Registro: %s%n", record);
        out.flush();
    }
}
