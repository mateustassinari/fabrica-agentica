package br.com.fabrica.adapter.model;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.AgentPort.CheckKind;
import br.com.fabrica.application.port.AgentPort.CheckOutcome;
import br.com.fabrica.application.port.AgentPort.CheckRun;
import br.com.fabrica.application.port.AgentPort.Checks;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O script de verdade, chamado como o Claude Code chama: o evento na entrada e a decisão na saída. */
class CheckHooksTest {

    private static final String JAVA_FILE = "{\"tool_name\": \"Edit\", \"tool_input\": {\"file_path\": \"/w/App.java\"}}";

    @TempDir
    private Path workspace;

    private CheckHooks hooks;

    /** O comando de mentira passa quando existe um arquivo "ok" na pasta de trabalho. */
    @BeforeEach
    void install() throws IOException {
        Files.writeString(workspace.resolve("build.sh"), """
                echo "saida do build"
                echo "detalhe com No such file" >&2
                test -e ok
                """);
        hooks = install(Duration.ofSeconds(20));
    }

    @AfterEach
    void close() throws IOException {
        hooks.close();
    }

    @Test
    void passingCheckLetsTheAgentGoOn() throws Exception {
        Files.createFile(workspace.resolve("ok"));

        assertThat(run("Stop", "{}").exit()).isZero();
        assertThat(run("PostToolUse", JAVA_FILE).exit()).isZero();

        assertThat(hooks.runs()).extracting(CheckRun::kind)
                .containsExactly(CheckKind.BEFORE_FINISH, CheckKind.AFTER_EDIT);
        assertThat(hooks.runs()).extracting(CheckRun::outcome).containsOnly(CheckOutcome.PASSED);
    }

    /** A saída padrão não pode ficar vazia: o Claude Code trataria "No such file" como script ausente. */
    @Test
    void failingCheckReturnsTheOutputToTheAgent() throws Exception {
        Answer answer = run("PostToolUse", JAVA_FILE);

        assertThat(answer.exit()).isEqualTo(2);
        assertThat(answer.error()).contains("saida do build", "No such file", "saída 1");
        assertThat(answer.output()).isNotBlank();
        assertThat(hooks.runs()).extracting(CheckRun::outcome).containsExactly(CheckOutcome.RETURNED);
    }

    @Test
    void agentIsSentBackOnlyUpToTheLimit() throws Exception {
        for (int i = 0; i < 2; i++) {
            assertThat(run("Stop", "{}").exit()).isEqualTo(2);
        }
        assertThat(run("Stop", "{}").exit()).isZero();

        assertThat(hooks.runs()).extracting(CheckRun::outcome)
                .containsExactly(CheckOutcome.RETURNED, CheckOutcome.RETURNED, CheckOutcome.GAVE_UP);
    }

    /** Erros de compilação no meio do caminho não gastam as voltas do fim. */
    @Test
    void editFailuresDoNotCountAsReturns() throws Exception {
        for (int i = 0; i < 4; i++) {
            run("PostToolUse", JAVA_FILE);
        }

        assertThat(run("Stop", "{}").exit()).isEqualTo(2);
    }

    @Test
    void onlyJavaFilesAreCompiled() throws Exception {
        assertThat(run("PostToolUse", JAVA_FILE.replace("App.java", "V1__create.sql")).exit()).isZero();
        assertThat(hooks.runs()).isEmpty();
    }

    @Test
    void withoutAnEditCommandOnlyTheFinalCheckIsInstalled() throws IOException {
        var checks = new Checks(List.of(), List.of("bash", "build.sh"), 3, Duration.ofSeconds(1));

        try (var onlyAtTheEnd = CheckHooks.install(checks)) {
            assertThat(onlyAtTheEnd.settings()).containsOnlyKeys("Stop");
        }
        assertThat(hooks.settings()).containsOnlyKeys("PostToolUse", "Stop");
    }

    @Test
    void checkThatHangsIsStoppedAndReturned() throws Exception {
        Files.writeString(workspace.resolve("build.sh"), "echo começou; sleep 30");
        hooks.close();
        hooks = install(Duration.ofSeconds(1));

        Answer answer = run("Stop", "{}");

        assertThat(answer.exit()).isEqualTo(2);
        assertThat(answer.error()).contains("começou", "saída 124");
    }

    private static CheckHooks install(Duration timeout) throws IOException {
        List<String> command = List.of("bash", "build.sh");
        return CheckHooks.install(new Checks(command, command, 2, timeout));
    }

    private record Answer(int exit, String output, String error) {
    }

    @SuppressWarnings("unchecked")
    private Answer run(String event, String input) throws Exception {
        var group = ((List<Map<String, Object>>) hooks.settings().get(event)).getFirst();
        var hook = ((List<Map<String, Object>>) group.get("hooks")).getFirst();
        List<String> command = new ArrayList<>(List.of((String) hook.get("command")));
        command.addAll((List<String>) hook.get("args"));
        var builder = new ProcessBuilder(command);
        builder.environment().put("CLAUDE_PROJECT_DIR", workspace.toString());
        Process process = builder.start();
        try (var stdin = process.getOutputStream()) {
            stdin.write(input.getBytes(StandardCharsets.UTF_8));
        }
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String error = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Answer(process.waitFor(), output, error);
    }
}
