package br.com.fabrica.adapter.model;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.AgentPort.Outcome;
import br.com.fabrica.application.port.AgentPort.Request;
import br.com.fabrica.application.port.AgentPort.Result;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.Role;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * O adaptador com um Claude Code de mentira, que devolve gravações. A gravação de sucesso veio de uma
 * chamada real (versão 2.1.354), com caminhos, ids e dados da conta trocados.
 */
class ClaudeCodeAgentTest {

    private static final String VERSION = "2.1.354";

    @TempDir
    private Path temp;

    private Path bin;
    private Path workspace;

    @BeforeEach
    void installFakeClaude() throws IOException {
        bin = Files.createDirectory(temp.resolve("bin"));
        workspace = Files.createDirectory(temp.resolve("workspace"));
        for (String name : List.of("fake-claude.sh", "success.jsonl", "usage-limit.jsonl", "error.jsonl")) {
            try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/claude-code/" + name))) {
                Files.copy(in, bin.resolve(name));
            }
        }
        bin.resolve("fake-claude.sh").toFile().setExecutable(true);
        Files.writeString(bin.resolve("version"), VERSION + " (Claude Code)\n");
    }

    @Test
    void successfulRunReturnsTextTokensCostAndWhatWasLoaded() throws IOException {
        Result result = run("success", agent(null));

        assertThat(result.outcome()).isEqualTo(Outcome.COMPLETED);
        assertThat(result.finalText()).isEqualTo("conteudo-de-teste-42\nNAO\nNENHUM");
        assertThat(result.turns()).isEqualTo(2);
        assertThat(result.model()).isEqualTo("claude-haiku-5-5");
        assertThat(result.agentVersion()).isEqualTo(VERSION);
        assertThat(result.usage().inputTokens()).isEqualTo(4);
        assertThat(result.usage().cacheWriteTokens()).isEqualTo(4070);
        assertThat(result.usage().cacheReadTokens()).isEqualTo(7082);
        assertThat(result.usage().outputTokens()).isEqualTo(368);
        assertThat(result.usage().totalTokens()).isEqualTo(4 + 4070 + 7082 + 368);
        assertThat(result.usage().costUsd()).isEqualByComparingTo(new BigDecimal("0.00106922"));
        assertThat(result.environment()).containsEntry("tools", List.of("Read"))
                .containsEntry("plugins", List.of("example-plugin"));
        assertThat(Files.readString(bin.resolve("cwd")).strip()).isEqualTo(workspace.toRealPath().toString());
    }

    /** Os passos saem das chamadas de ferramenta, com o caminho relativo à pasta; a conversa fica inteira. */
    @Test
    void stepsAndTheWholeConversationAreKept() {
        Result result = run("success", agent(null));

        assertThat(result.steps()).containsExactly("Read hello.txt");
        assertThat(result.transcript()).hasSize(6);
        assertThat(result.transcript().getFirst()).contains("\"subtype\": \"init\"");
    }

    @Test
    void theWorkspaceItselfIsNotAStepOutside() {
        Result result = run("root", agent(null));

        assertThat(result.steps()).contains("Glob .");
        assertThat(result.outsideSteps()).doesNotContain("Glob .");
    }

    @Test
    void agentRunsIsolatedFromPersonalSettingsAndWithoutInternetTools() throws IOException {
        run("success", agent(null));

        List<String> args = Files.readAllLines(bin.resolve("args"));
        assertThat(args).containsSequence("--output-format", "stream-json")
                .containsSequence("--permission-mode", "dontAsk")
                .containsSequence("--tools", "Read,Edit")
                .containsSequence("--disallowedTools", "WebFetch,WebSearch")
                .contains("--no-session-persistence", "--strict-mcp-config", "--disable-slash-commands")
                .doesNotContain("--dangerously-skip-permissions");
        assertThat(environment()).contains(
                "CLAUDE_CONFIG_DIR=" + temp.resolve("config"),
                "CLAUDE_CODE_DISABLE_AUTO_MEMORY=1",
                "CLAUDE_CODE_DISABLE_CLAUDE_MDS=1",
                "DISABLE_AUTOUPDATER=1");
    }

    /** Segredos da máquina, como tokens do GitHub, não chegam ao agente. Só passa a chave configurada. */
    @Test
    void onlyTheConfiguredKeyReachesTheAgent() throws IOException {
        run("success", agent(null));
        assertThat(environment()).noneMatch(line -> line.startsWith("ANTHROPIC_API_KEY="))
                .noneMatch(line -> line.startsWith("GITHUB_TOKEN=") || line.startsWith("GH_TOKEN="))
                .allMatch(line -> List.of("PATH", "HOME", "LANG", "LC_ALL", "USER", "TMPDIR", "SHELL", "PWD", "SHLVL",
                        "_", "CLAUDE_CONFIG_DIR", "CLAUDE_CODE_DISABLE_AUTO_MEMORY", "CLAUDE_CODE_DISABLE_CLAUDE_MDS",
                        "DISABLE_AUTOUPDATER", "OLDPWD", "JAVA_HOME", "GRADLE_OPTS").contains(line.substring(0, line.indexOf('='))));

        run("success", agent("chave-de-teste"));
        assertThat(environment()).contains("ANTHROPIC_API_KEY=chave-de-teste");
    }

    @Test
    void webToolsAreRemovedEvenWhenRequested() throws IOException {
        run("success", agent(null), List.of("Read", "WebFetch", "Bash", "WebSearch"));

        assertThat(Files.readAllLines(bin.resolve("args"))).containsSequence("--tools", "Read,Bash");
    }

    /** A regra libera o uso sem perguntar; a ferramenta vai pelo nome. Comando fora da regra é recusado. */
    @Test
    void permissionRulesAllowOnlyTheGivenCommands() throws IOException {
        run("success", agent(null), List.of("Read", "Edit", "Bash(./gradlew test:*)", "Bash(git status)"));

        List<String> args = Files.readAllLines(bin.resolve("args"));
        assertThat(args).containsSequence("--tools", "Read,Edit,Bash")
                .containsSequence("--allowedTools", "Read,Edit,Bash(./gradlew test:*),Bash(git status)");
        assertThat(environment()).contains("GRADLE_OPTS=-Dorg.gradle.daemon=false");
    }

    /** As ferramentas de arquivo só alcançam a pasta de trabalho, e nela os caminhos protegidos são recusados. */
    @Test
    void agentIsConfinedToTheWorkspaceAndCannotEditProtectedPaths() throws IOException {
        Files.writeString(bin.resolve("scenario"), "success");
        new ClaudeCodeAgent(settings(null)).work(new Request(Role.SOLO, workspace, "regras", "tarefa",
                List.of("Read", "Edit"), "modelo", Duration.ofSeconds(30),
                ProtectedPaths.of(List.of("AGENTS.md", "**/build.gradle.kts")), null));

        assertThat(Files.readAllLines(bin.resolve("args"))).contains("--restricted");
        JsonNode sent = sentSettings();
        JsonNode permissions = sent.path("permissions");
        assertThat(permissions.path("blockReadsOutsideWorkingDirectories").asBoolean()).isTrue();
        assertThat(permissions.path("blockWritesOutsideWorkingDirectories").asBoolean()).isTrue();
        assertThat(permissions.path("deny").valueStream().map(JsonNode::asString)).containsExactly(
                "Edit(/" + workspace + "/AGENTS.md)", "Edit(/" + workspace + "/**/build.gradle.kts)");
        assertThat(sent.has("hooks")).isFalse();
    }

    @Test
    void checksRunAsHooksAndTheirResultsComeBack() throws IOException {
        Files.writeString(bin.resolve("scenario"), "checks");
        var checks = new AgentPort.Checks(List.of("./gradlew", "testClasses"), List.of("./gradlew", "test"), 3,
                Duration.ofMinutes(5));

        Result result = new ClaudeCodeAgent(settings(null)).work(new Request(Role.SOLO, workspace, "regras", "tarefa",
                List.of("Read"), "modelo", Duration.ofSeconds(30), ProtectedPaths.of(List.of()), checks));

        assertThat(result.checks()).extracting(AgentPort.CheckRun::outcome)
                .containsExactly(AgentPort.CheckOutcome.RETURNED, AgentPort.CheckOutcome.PASSED);
        assertThat(result.returns()).isEqualTo(1);
        assertThat(result.finishedGreen()).isTrue();
        JsonNode hooks = sentSettings().path("hooks");
        assertThat(hooks.path("PostToolUse").path(0).path("matcher").asString()).isEqualTo("Edit|Write");
        assertThat(hooks.path("PostToolUse").path(0).path("hooks").path(0).path("args").valueStream()
                .map(JsonNode::asString)).contains("AFTER_EDIT").endsWith("./gradlew", "testClasses");
        assertThat(hooks.path("Stop").path(0).path("hooks").path(0).path("args").valueStream()
                .map(JsonNode::asString)).contains("BEFORE_FINISH", "3", "300").endsWith("./gradlew", "test");
        Path folder = Path.of(Files.readString(bin.resolve("checks-folder")).strip());
        assertThat(folder).doesNotExist();
        assertThat(folder.startsWith(workspace)).isFalse();
    }

    /** O texto da tarefa vai como argumento, sem shell: aspas e ponto e vírgula não viram comando. */
    @Test
    void taskTextIsNeverRunAsACommand() throws IOException {
        Path marker = temp.resolve("invadido");
        String task = "faça X\"; touch " + marker + "; echo \"";

        new ClaudeCodeAgent(settings(null)).work(request(task, List.of("Read")));

        assertThat(marker).doesNotExist();
        assertThat(Files.readAllLines(bin.resolve("args"))).contains(task);
    }

    /** Uma spec costuma começar com um item de lista. Nada depois de "--" é lido como opção. */
    @Test
    void taskThatLooksLikeAnOptionIsStillTheTask() throws IOException {
        Files.writeString(bin.resolve("scenario"), "success");
        String task = "--dangerously-skip-permissions";

        new ClaudeCodeAgent(settings(null)).work(request(task, List.of("Read")));

        assertThat(Files.readAllLines(bin.resolve("args"))).endsWith("--", task).containsOnlyOnce(task);
    }

    @Test
    void linesThatAreNotJsonAreIgnored() {
        assertThat(run("noisy", agent(null)).outcome()).isEqualTo(Outcome.COMPLETED);
    }

    @Test
    void usageLimitIsReportedApart() {
        Result result = run("limit", agent(null));

        assertThat(result.outcome()).isEqualTo(Outcome.USAGE_LIMIT);
        assertThat(result.failure()).contains("Limite de uso");
    }

    @Test
    void errorResultIsAFailureButKeepsWhatWasSpent() {
        Result result = run("error", agent(null));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.failure()).contains("error_max_turns");
        assertThat(result.usage().costUsd()).isEqualByComparingTo("0.0123");
        assertThat(result.turns()).isEqualTo(30);
    }

    /** O que as regras recusaram fica registrado, sem o conteúdo que o agente tentou gravar. */
    @Test
    void refusedToolCallsAreRecorded() {
        Result result = run("error", agent(null));

        assertThat(result.environment().get("denied")).containsExactly("Bash: curl https://example.com", "Write");
        assertThat(run("success", agent(null)).environment().get("denied")).isEmpty();
    }

    @Test
    void programThatDiesWithoutResultIsAFailureWithTheReason() {
        Result result = run("crash", agent(null));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.failure()).contains("terminou com 3", "falha ao iniciar");
    }

    @Test
    void otherVersionIsRefusedBeforeAnyWork() throws IOException {
        Files.writeString(bin.resolve("version"), "9.9.9 (Claude Code)\n");

        Result result = run("success", agent(null));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.failure()).contains("9.9.9", VERSION);
        assertThat(bin.resolve("args")).doesNotExist();
    }

    @Test
    void missingProgramIsAFailure() {
        var settings = new ClaudeCodeAgent.Settings(temp.resolve("nao-existe").toString(), temp.resolve("config"),
                VERSION, null);

        assertThat(new ClaudeCodeAgent(settings).work(request("tarefa", List.of())).outcome())
                .isEqualTo(Outcome.FAILED);
    }

    /** Passado o tempo, o agente e o que ele abriu param. */
    @Test
    void agentThatTakesTooLongIsStoppedWithItsChildren() throws Exception {
        Files.writeString(bin.resolve("scenario"), "slow");
        var slow = new Request(Role.BUILDER, workspace, "regras", "tarefa", List.of(), "claude-haiku-5-5",
                Duration.ofSeconds(2));

        Result result = new ClaudeCodeAgent(settings(null)).work(slow);

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.failure()).contains("tempo máximo");
        long child = Long.parseLong(Files.readString(bin.resolve("child")).strip());
        Optional<ProcessHandle> handle = ProcessHandle.of(child);
        if (handle.isPresent()) {
            handle.get().onExit().get(5, TimeUnit.SECONDS);
        }
        assertThat(ProcessHandle.of(child).map(ProcessHandle::isAlive)).isNotEqualTo(Optional.of(true));
    }

    private Result run(String scenario, ClaudeCodeAgent agent) {
        return run(scenario, agent, List.of("Read", "Edit"));
    }

    private Result run(String scenario, ClaudeCodeAgent agent, List<String> tools) {
        try {
            Files.writeString(bin.resolve("scenario"), scenario);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return agent.work(request("Leia hello.txt", tools));
    }

    private Request request(String task, List<String> tools) {
        return new Request(Role.BUILDER, workspace, "regras do papel", task, tools, "claude-haiku-5-5",
                Duration.ofSeconds(30));
    }

    private ClaudeCodeAgent agent(String apiKey) {
        return new ClaudeCodeAgent(settings(apiKey));
    }

    private ClaudeCodeAgent.Settings settings(String apiKey) {
        return new ClaudeCodeAgent.Settings(bin.resolve("fake-claude.sh").toString(), temp.resolve("config"), VERSION,
                apiKey);
    }

    private JsonNode sentSettings() throws IOException {
        List<String> args = Files.readAllLines(bin.resolve("args"));
        return JsonMapper.builder().build().readTree(args.get(args.indexOf("--settings") + 1));
    }

    private List<String> environment() throws IOException {
        return Files.readAllLines(bin.resolve("env"));
    }
}
