package br.com.fabrica.adapter.archive;

import br.com.fabrica.application.Trial;
import br.com.fabrica.application.Verification;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.BuildPort;
import br.com.fabrica.application.port.TrialArchive;
import br.com.fabrica.application.port.VerificationArchive;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

/**
 * Uma pasta por tentativa: {@code trial.json} (o pedido, a resposta, os passos e o custo),
 * {@code diff.patch} (o que mudou) e {@code transcript.jsonl} (a conversa inteira do agente).
 * Cada verificação acrescenta {@code verification-<n>.json}, com o resultado, e a saída de cada build.
 * Arquivos simples, para ler sem a Fábrica.
 */
public final class FileTrialArchive implements TrialArchive, VerificationArchive {

    static final String SUMMARY = "trial.json";
    static final String PATCH = "diff.patch";
    static final String TRANSCRIPT = "transcript.jsonl";

    /** Onde a pasta de trabalho aparece no registro publicado. */
    static final String PUBLIC_WORKSPACE = "/workspace";

    private static final JsonMapper JSON = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
    private static final JsonMapper LINES = JsonMapper.builder().build();

    /** Campos que identificam a máquina, a conta ou a sessão. Saem de qualquer lugar do registro publicado. */
    private static final Set<String> PRIVATE_FIELDS = Set.of("session_id", "uuid", "credential_expires_at",
            "memory_paths", "scratchpad_path", "messaging_socket_path", "original_cwd", "apiKeySource", "written_at",
            "plugins", "skills", "agents", "slash_commands", "terminal_slash_commands", "signature", "parent_tool_use_id",
            "rate_limit_info", "modelUsage", "model_usage_since_last_result", "startup_timing");

    /** Do início da sessão, só estes campos ficam: o resto é configuração interna do programa e da conta. */
    private static final List<String> PUBLIC_INIT = List.of("type", "subtype", "cwd", "model", "tools",
            "mcp_servers", "permissionMode", "claude_code_version");

    /** Na conversa publicada, só estes eventos ficam. */
    private static final Set<String> PUBLIC_EVENTS = Set.of("system", "assistant", "user", "result");

    private final Path root;
    private final String home;
    private final String user;

    public FileTrialArchive(Path root) {
        this(root, System.getProperty("user.home", ""), System.getProperty("user.name", ""));
    }

    /** Com a pasta pessoal e o usuário explícitos, para testar a limpeza. */
    FileTrialArchive(Path root, String home, String user) {
        this.root = root.toAbsolutePath().normalize();
        this.home = home;
        this.user = user;
    }

    @Override
    public Path save(Trial trial) {
        Path folder = root.resolve(trial.id().toString());
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve(PATCH), trial.diff().patch());
            Files.write(folder.resolve(TRANSCRIPT), trial.result().transcript());
            Files.writeString(folder.resolve(SUMMARY), JSON.writeValueAsString(summary(trial)));
            return folder;
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível guardar a tentativa", e);
        }
    }

    @Override
    public Path save(Path trial, Verification verification) {
        if (!Files.exists(trial.resolve(SUMMARY))) {
            throw new IllegalArgumentException("Pasta sem o registro de um trabalho: " + trial);
        }
        int number = 1;
        while (Files.exists(trial.resolve("verification-" + number + ".json"))) {
            number++;
        }
        String name = "verification-" + number;
        try {
            List<Map<String, Object>> builds = new ArrayList<>();
            for (Verification.Build build : verification.builds()) {
                String log = name + "-build-" + (builds.size() + 1) + ".log";
                Files.writeString(trial.resolve(log), build.run().log());
                builds.add(build(build, log));
            }
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("verdict", verification.verdict().name());
            summary.put("artifact", verification.artifact().hex());
            summary.put("reasons", verification.reasons());
            summary.put("tookSeconds", verification.took().toSeconds());
            summary.put("builds", builds);
            return Files.writeString(trial.resolve(name + ".json"), JSON.writeValueAsString(summary));
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível guardar a verificação", e);
        }
    }

    private static Map<String, Object> build(Verification.Build build, String log) {
        BuildPort.BuildRun run = build.run();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("scope", build.scope().name());
        summary.put("outcome", run.outcome().name());
        summary.put("tookSeconds", run.took().toSeconds());
        summary.put("tests", run.tests().total());
        summary.put("failedTests", run.tests().failed());
        summary.put("skippedTests", run.tests().skipped());
        summary.put("problems", run.problems());
        summary.put("log", log);
        return summary;
    }

    /**
     * Copia um registro para publicar, sem dados da máquina nem da conta: caminhos pessoais, ids de
     * sessão, plugins e limites de uso saem. Se ainda sobrar algo pessoal, nada é escrito.
     *
     * @return a pasta criada
     */
    public Path export(Path trial, Path destination) {
        try {
            JsonNode summary = JSON.readTree(Files.readString(trial.resolve(SUMMARY)));
            String workspace = summary.path("workspace").asString("");
            var cleaner = new Cleaner(workspace);

            ObjectNode cleanSummary = (ObjectNode) cleaner.clean(summary);
            cleanSummary.put("workspace", PUBLIC_WORKSPACE);
            ((ObjectNode) cleanSummary.path("agent")).remove("environment");
            List<String> cleanTranscript = new ArrayList<>();
            Path transcript = trial.resolve(TRANSCRIPT);
            if (Files.exists(transcript)) {
                for (String line : Files.readAllLines(transcript)) {
                    JsonNode event = LINES.readTree(line);
                    String type = event.path("type").asString("");
                    boolean init = type.equals("system") && event.path("subtype").asString("").equals("init");
                    if (init) {
                        ObjectNode kept = LINES.createObjectNode();
                        PUBLIC_INIT.stream().filter(event::has).forEach(field -> kept.set(field, event.get(field)));
                        cleanTranscript.add(LINES.writeValueAsString(cleaner.clean(kept)));
                    } else if (PUBLIC_EVENTS.contains(type) && !type.equals("system")) {
                        cleanTranscript.add(LINES.writeValueAsString(cleaner.clean(event)));
                    }
                }
            }
            String cleanPatch = cleaner.text(Files.readString(trial.resolve(PATCH)));

            String summaryText = JSON.writeValueAsString(cleanSummary);
            String transcriptText = String.join("\n", cleanTranscript);
            requireNothingPersonal(summaryText + "\n" + transcriptText + "\n" + cleanPatch);

            Files.createDirectories(destination);
            Files.writeString(destination.resolve(SUMMARY), summaryText);
            Files.writeString(destination.resolve(PATCH), cleanPatch);
            Files.write(destination.resolve(TRANSCRIPT), cleanTranscript);
            return destination;
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível exportar a tentativa", e);
        }
    }

    /** A última barreira: se a limpeza deixar passar a pasta pessoal ou o usuário, nada é escrito. */
    private void requireNothingPersonal(String text) {
        for (String personal : List.of(home, user)) {
            if (personal.length() >= 3 && text.contains(personal)) {
                throw new IllegalStateException("O registro ainda tem um dado pessoal (" + personal
                        + "); confira e limpe à mão antes de publicar");
            }
        }
    }

    /** Troca a pasta de trabalho e a pasta pessoal por nomes neutros e tira os campos privados. */
    private final class Cleaner {

        private final String workspace;

        Cleaner(String workspace) {
            this.workspace = workspace;
        }

        JsonNode clean(JsonNode node) {
            if (node.isObject()) {
                ObjectNode copy = LINES.createObjectNode();
                for (var entry : node.properties()) {
                    if (!PRIVATE_FIELDS.contains(entry.getKey())) {
                        copy.set(entry.getKey(), clean(entry.getValue()));
                    }
                }
                return copy;
            }
            if (node.isArray()) {
                ArrayNode copy = LINES.createArrayNode();
                node.forEach(item -> copy.add(clean(item)));
                return copy;
            }
            if (node.isString()) {
                return StringNode.valueOf(text(node.asString()));
            }
            return node;
        }

        String text(String text) {
            String clean = workspace.isEmpty() ? text : text.replace(workspace, PUBLIC_WORKSPACE);
            return home.length() >= 3 ? clean.replace(home, "~") : clean;
        }
    }

    private static Map<String, Object> check(AgentPort.CheckRun run) {
        Map<String, Object> check = new LinkedHashMap<>();
        check.put("kind", run.kind().name());
        check.put("outcome", run.outcome().name());
        check.put("tookMillis", run.took().toMillis());
        return check;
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
        agent.put("steps", result.steps());
        agent.put("outsideSteps", result.outsideSteps());
        agent.put("checks", result.checks().stream().map(FileTrialArchive::check).toList());
        agent.put("finalText", result.finalText());
        agent.put("usage", usage);

        Map<String, Object> diff = new LinkedHashMap<>();
        diff.put("hash", trial.diff().hash().hex());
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
