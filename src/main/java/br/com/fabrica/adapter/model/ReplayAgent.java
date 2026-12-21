package br.com.fabrica.adapter.model;

import br.com.fabrica.adapter.repo.GitCommand;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Repete uma tentativa gravada sem chamar a IA: aplica o diff gravado na pasta de trabalho e devolve a
 * resposta, os passos e o custo gravados. Quem vê o repositório roda a Fábrica de ponta a ponta sem conta
 * (ADR 8). A cópia, o diff e os caminhos protegidos rodam de verdade; só o agente é a gravação.
 */
public final class ReplayAgent implements AgentPort {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Recording recording;

    public ReplayAgent(Recording recording) {
        this.recording = recording;
    }

    /** O que a gravação traz: de onde a tentativa partiu, o pedido e o que o agente fez. */
    public record Recording(Path folder, RepoPort.Source source, String task, Result result, String patch) {

        public static Recording load(Path folder) {
            try {
                JsonNode summary = JSON.readTree(Files.readString(folder.resolve("trial.json")));
                JsonNode source = summary.path("source");
                String directory = source.path("directory").asString("");
                JsonNode agent = summary.path("agent");
                JsonNode usage = agent.path("usage");
                Path transcriptFile = folder.resolve("transcript.jsonl");
                List<String> transcript = Files.exists(transcriptFile) ? Files.readAllLines(transcriptFile) : List.of();
                var result = new Result(Outcome.valueOf(agent.path("outcome").asString()),
                        agent.path("finalText").asString(""),
                        new Usage(usage.path("inputTokens").asLong(0), usage.path("cacheWriteTokens").asLong(0),
                                usage.path("cacheReadTokens").asLong(0), usage.path("outputTokens").asLong(0),
                                usage.path("costUsd").isNumber() ? usage.path("costUsd").decimalValue() : BigDecimal.ZERO),
                        agent.path("model").asString(""), agent.path("version").asString(""),
                        agent.path("turns").asInt(0), Map.of("replay", List.of(folder.toString())),
                        agent.path("failure").asString(""), strings(agent.path("steps")), transcript);
                return new Recording(folder, new RepoPort.Source(source.path("repository").asString("."),
                        source.path("revision").asString(), directory.isEmpty() ? null : new WorkspacePath(directory)),
                        summary.path("task").asString(""), result, Files.readString(folder.resolve("diff.patch")));
            } catch (IOException e) {
                throw new UncheckedIOException("Não foi possível ler a gravação em " + folder, e);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Gravação inválida em " + folder + ": " + e.getMessage(), e);
            }
        }

        private static List<String> strings(JsonNode array) {
            List<String> values = new ArrayList<>();
            array.forEach(item -> values.add(item.asString("")));
            return values;
        }
    }

    @Override
    public Result work(Request request) {
        if (!recording.patch().isBlank()) {
            try {
                Path patch = Files.createTempFile("fabrica-replay-", ".patch");
                try {
                    Files.writeString(patch, recording.patch());
                    GitCommand.run(request.workspace(), List.of("apply", "--binary", patch.toString()));
                } finally {
                    Files.deleteIfExists(patch);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (GitCommand.GitException e) {
                return new Result(Outcome.FAILED, "", Usage.NONE, recording.result().model(),
                        recording.result().agentVersion(), 0, recording.result().environment(),
                        "O diff gravado não se aplica a esta cópia: " + e.getMessage());
            }
        }
        return recording.result();
    }
}
