package br.com.fabrica.cli;

import br.com.fabrica.adapter.archive.FileTrialArchive;
import br.com.fabrica.adapter.model.ReplayAgent;
import br.com.fabrica.application.Trial;
import br.com.fabrica.application.TryTask;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.RoundingMode;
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
import picocli.CommandLine.ParameterException;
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
    private final ObjectProvider<FileTrialArchive> archive;

    @Spec
    private @Nullable CommandSpec spec;

    @Option(names = "--repo", defaultValue = ".", description = "Repositório do alvo (padrão: ${DEFAULT-VALUE})")
    private String repository = ".";

    @Option(names = "--revision", description = "Tag, branch ou commit de partida")
    private @Nullable String revision;

    @Option(names = "--directory", description = "Pasta do alvo dentro do repositório")
    private @Nullable String directory;

    @Option(names = "--task", description = "O que o Builder deve fazer")
    private @Nullable String task;

    @Option(names = "--protected", description = "Arquivo com os caminhos que o agente não pode alterar")
    private @Nullable Path protectedFile;

    @Option(names = "--model", defaultValue = "claude-sonnet-5-5", description = "Modelo (padrão: ${DEFAULT-VALUE})")
    private String model = "claude-sonnet-5-5";

    @Option(names = "--timeout-minutes", defaultValue = "20", description = "Tempo máximo (padrão: ${DEFAULT-VALUE})")
    private int timeoutMinutes = 20;

    @Option(names = "--replay", description = "Repete uma tentativa gravada, sem IA; origem e tarefa vêm da gravação")
    private @Nullable Path replay;

    @Option(names = "--export", description = "Copia o registro, sem dados pessoais, para esta pasta")
    private @Nullable Path export;

    public TryCommand(ObjectProvider<TryTask> tryTask, ObjectProvider<FileTrialArchive> archive) {
        this.tryTask = tryTask;
        this.archive = archive;
    }

    @Override
    public Integer call() throws IOException {
        CommandSpec command = Objects.requireNonNull(spec, "o picocli injeta o spec");
        TryTask flow = tryTask.getObject();
        RepoPort.Source source;
        String request;
        if (replay != null) {
            var recording = ReplayAgent.Recording.load(replay);
            flow = flow.withAgent(new ReplayAgent(recording));
            source = recording.source();
            request = recording.task();
        } else {
            if (revision == null || task == null) {
                throw new ParameterException(command.commandLine(), "Informe --revision e --task, ou --replay");
            }
            source = new RepoPort.Source(repository, revision, directory == null ? null : new WorkspacePath(directory));
            request = task;
        }
        var protectedPaths = protectedFile == null
                ? ProtectedPaths.of(List.of())
                : ProtectedPaths.parse(Files.readString(protectedFile));
        var outcome = flow.run(new TryTask.Request(source, request, protectedPaths, model,
                Duration.ofMinutes(timeoutMinutes)));
        PrintWriter out = command.commandLine().getOut();
        print(out, outcome.trial(), outcome.record());
        if (export != null) {
            out.printf("Exportado sem dados pessoais para: %s%n", archive.getObject().export(outcome.record(), export));
            out.flush();
        }
        boolean ok = outcome.trial().result().outcome() == AgentPort.Outcome.COMPLETED
                && outcome.trial().protectedTouched().isEmpty();
        return ok ? 0 : 1;
    }

    private void print(PrintWriter out, Trial trial, Path record) {
        AgentPort.Result result = trial.result();
        AgentPort.Usage usage = result.usage();
        if (replay != null) {
            out.printf("Repetição sem IA da gravação em %s%n", replay);
        }
        out.printf("Tarefa: %s%n", trial.task());
        if (!result.steps().isEmpty()) {
            out.printf("Passos do agente (%d):%n", result.steps().size());
            result.steps().forEach(step -> out.printf("  %s%n", step));
        }
        out.printf("Resultado: %s%n", result.outcome());
        if (!result.failure().isEmpty()) {
            out.printf("Motivo: %s%n", result.failure());
        }
        out.printf("Agente: Claude Code %s, modelo %s, %d turnos, %d s%n", result.agentVersion(), result.model(),
                result.turns(), trial.took().toSeconds());
        out.printf("Tokens: %d (entrada %d, cache gravado %d, cache lido %d, saída %d)%n", usage.totalTokens(),
                usage.inputTokens(), usage.cacheWriteTokens(), usage.cacheReadTokens(), usage.outputTokens());
        out.printf("Custo pela tabela da API: US$ %s%n", usage.costUsd().setScale(4, RoundingMode.HALF_UP).toPlainString());
        out.printf("Arquivos alterados (%d):%n", trial.diff().changedFiles().size());
        trial.diff().changedFiles().forEach(file -> out.printf("  %s%n", file));
        if (!trial.protectedTouched().isEmpty()) {
            out.printf("ATENÇÃO, caminhos protegidos alterados: %s%n", trial.protectedTouched());
        }
        if (!result.finalText().isBlank()) {
            out.printf("Resposta do agente:%n%s%n", result.finalText().strip());
        }
        out.printf("Pasta de trabalho: %s%n", trial.workspace());
        out.printf("Registro: %s%n", record);
        out.flush();
    }
}
