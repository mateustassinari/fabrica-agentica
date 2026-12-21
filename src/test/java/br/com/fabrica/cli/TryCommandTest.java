package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.adapter.archive.FileTrialArchive;
import br.com.fabrica.application.TryTask;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import picocli.CommandLine;

class TryCommandTest {

    @TempDir
    private Path temp;

    @Test
    void printsTheOutcomeAndSucceedsWhenTheAgentFinishesWithinTheRules() {
        var agent = new FakeAgent().writes(Role.BUILDER, Map.of("src/Version.java", "class Version {}"), "feito");
        var output = new StringWriter();

        int exit = cli(agent, output).execute("--revision", "r1-start", "--task", "Crie GET /version");

        assertThat(exit).isZero();
        assertThat(output.toString()).contains("Resultado: COMPLETED", "src/Version.java", "Custo pela tabela da API",
                "Registro:");
    }

    @Test
    void failsWhenAProtectedPathChanges() throws IOException {
        Path list = Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        var agent = new FakeAgent().writes(Role.BUILDER, Map.of("AGENTS.md", "mudou"), "feito");
        var output = new StringWriter();

        int exit = cli(agent, output).execute("--revision", "r1-start", "--task", "x", "--protected", list.toString());

        assertThat(exit).isEqualTo(1);
        assertThat(output.toString()).contains("caminhos protegidos alterados", "AGENTS.md");
    }

    @Test
    void replayNeedsNoRevisionNorTaskAndShowsTheRecordedSteps() throws IOException {
        Path recording = Files.createDirectories(temp.resolve("gravacao"));
        Files.writeString(recording.resolve("trial.json"), """
                {"source": {"repository": ".", "revision": "r1-start", "directory": ""}, "task": "Crie GET /version",
                 "agent": {"outcome": "COMPLETED", "finalText": "feito", "model": "claude-sonnet-5-5",
                           "version": "2.1.354", "turns": 7, "steps": ["Read AGENTS.md", "Write src/V.java"],
                           "usage": {"inputTokens": 10, "outputTokens": 20, "costUsd": 0.06}}}
                """);
        Files.writeString(recording.resolve("diff.patch"), """
                diff --git a/src/V.java b/src/V.java
                new file mode 100644
                --- /dev/null
                +++ b/src/V.java
                @@ -0,0 +1 @@
                +class V {}
                """);
        var output = new StringWriter();

        int exit = cli(new FakeAgent(), output).execute("--replay", recording.toString());

        assertThat(exit).isZero();
        assertThat(output.toString()).contains("Repetição sem IA", "Read AGENTS.md", "Write src/V.java",
                "Tarefa: Crie GET /version", "src/V.java", "US$ 0.0600");
    }

    @Test
    void revisionAndTaskAreRequired() {
        var cli = cli(new FakeAgent(), new StringWriter()).setErr(new PrintWriter(new StringWriter()));

        assertThat(cli.execute("--task", "x")).isEqualTo(CommandLine.ExitCode.USAGE);
        assertThat(cli.execute("--revision", "r1-start")).isEqualTo(CommandLine.ExitCode.USAGE);
    }

    private CommandLine cli(FakeAgent agent, StringWriter output) {
        var repo = new FakeRepo(temp).revision(".", "r1-start", Map.of("AGENTS.md", "regras", "src/App.java", "class App {}"));
        var tryTask = new TryTask(repo, agent, trial -> temp.resolve("registro"), Clock.systemUTC());
        var beans = new StaticListableBeanFactory(Map.of("tryTask", tryTask));
        return new CommandLine(new TryCommand(beans.getBeanProvider(TryTask.class),
                beans.getBeanProvider(FileTrialArchive.class))).setOut(new PrintWriter(output));
    }
}
