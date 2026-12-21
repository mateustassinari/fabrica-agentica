package br.com.fabrica.adapter.archive;

import br.com.fabrica.application.Trial;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.TrialArchive;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uma pasta por tentativa, com {@code trial.json} (o que foi pedido, o que o agente respondeu e quanto
 * custou) e {@code diff.patch} (o que mudou). Arquivos simples, para ler sem a Fábrica.
 */
public final class FileTrialArchive implements TrialArchive {

    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private final Path root;

    public FileTrialArchive(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public Path save(Trial trial) {
        Path folder = root.resolve(trial.id().toString());
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("diff.patch"), trial.diff().patch());
            Files.writeString(folder.resolve("trial.json"), JSON.writeValueAsString(summary(trial)));
            return folder;
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível guardar a tentativa", e);
        }
    }

    private static Map<String, Object> summary(Trial trial) {
        AgentPort.Result result = trial.result();
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("repository", trial.source().repository());
        source.put("revision", trial.source().revision());
        source.put("directory", trial.source().directory() == null ? "" : trial.source().directory().value());

        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("inputTokens", result.usage().inputTokens());
        usage.put("cacheWriteTokens", result.usage().cacheWriteTokens());
        usage.put("cacheReadTokens", result.usage().cacheReadTokens());
        usage.put("outputTokens", result.usage().outputTokens());
        usage.put("totalTokens", result.usage().totalTokens());
        usage.put("costUsd", result.usage().costUsd());

        Map<String, Object> agent = new LinkedHashMap<>();
        agent.put("outcome", result.outcome().name());
        agent.put("model", result.model());
        agent.put("version", result.agentVersion());
        agent.put("turns", result.turns());
        agent.put("environment", result.environment());
        agent.put("failure", result.failure());
        agent.put("finalText", result.finalText());
        agent.put("usage", usage);

        Map<String, Object> diff = new LinkedHashMap<>();
        diff.put("hash", trial.diff().hash().toString());
        diff.put("changedFiles", trial.diff().changedFiles().stream().map(WorkspacePath::value).toList());
        diff.put("protectedTouched", trial.protectedTouched().stream().map(WorkspacePath::value).toList());

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", trial.id().toString());
        summary.put("startedAt", trial.startedAt().toString());
        summary.put("tookSeconds", trial.took().toSeconds());
        summary.put("source", source);
        summary.put("workspace", trial.workspace().toString());
        summary.put("task", trial.task());
        summary.put("agent", agent);
        summary.put("diff", diff);
        return summary;
    }
}
