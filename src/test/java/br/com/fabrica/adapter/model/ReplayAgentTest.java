package br.com.fabrica.adapter.model;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.adapter.archive.FileTrialArchive;
import br.com.fabrica.adapter.repo.GitCommand;
import br.com.fabrica.adapter.repo.GitWorkspaces;
import br.com.fabrica.application.TryTask;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.Role;
import br.com.fabrica.domain.WorkspacePath;
import br.com.fabrica.fake.FakeAgent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uma tentativa gravada, repetida sem IA, chega ao mesmo diff da original. */
class ReplayAgentTest {

    @TempDir
    private Path temp;

    private Path origin;
    private GitWorkspaces repo;

    @BeforeEach
    void createOrigin() throws IOException {
        origin = Files.createDirectories(temp.resolve("origin/app"));
        Files.writeString(origin.resolve("App.java"), "class App {}\n");
        Files.writeString(origin.resolve("AGENTS.md"), "regras\n");
        Path root = temp.resolve("origin");
        GitCommand.run(root, List.of("init", "--quiet", "--initial-branch=main"));
        GitCommand.run(root, List.of("add", "--all"));
        GitCommand.run(root, List.of("commit", "--quiet", "--message=inicio"));
        GitCommand.run(root, List.of("tag", "inicio"));
        repo = new GitWorkspaces(temp.resolve("workspaces"));
    }

    @Test
    void replayReachesTheSameDiffWithoutCallingTheModel() throws IOException {
        var source = new RepoPort.Source(temp.resolve("origin").toString(), "inicio", new WorkspacePath("app"));
        var original = new FakeAgent().writes(Role.BUILDER, Map.of("Version.java", "class Version {}\n"), "feito");
        var archive = new FileTrialArchive(temp.resolve("trials"));
        var flow = new TryTask(repo, original, archive, Clock.systemUTC());
        var first = flow.run(request(source));

        var recording = ReplayAgent.Recording.load(first.record());
        var replayed = flow.withAgent(new ReplayAgent(recording)).run(request(recording.source()));

        assertThat(recording.task()).isEqualTo("Crie GET /version");
        assertThat(replayed.trial().diff().hash()).isEqualTo(first.trial().diff().hash());
        assertThat(replayed.trial().diff().changedFiles()).containsExactly(new WorkspacePath("Version.java"));
        assertThat(replayed.trial().result().finalText()).isEqualTo("feito");
        assertThat(replayed.trial().result().environment()).containsKey("replay");
    }

    @Test
    void recordingThatDoesNotFitTheCopyFails() throws IOException {
        var source = new RepoPort.Source(temp.resolve("origin").toString(), "inicio", new WorkspacePath("app"));
        Path folder = Files.createDirectories(temp.resolve("gravacao"));
        Files.writeString(folder.resolve("trial.json"), """
                {"source": {"repository": "%s", "revision": "inicio", "directory": "app"}, "task": "x",
                 "agent": {"outcome": "COMPLETED", "finalText": "", "model": "m", "version": "v", "turns": 1,
                           "steps": [], "usage": {"costUsd": 0}}}
                """.formatted(source.repository()));
        Files.writeString(folder.resolve("diff.patch"), """
                --- a/Inexistente.java
                +++ b/Inexistente.java
                @@ -1 +1 @@
                -class Inexistente {}
                +class Inexistente { int x; }
                """);

        var recording = ReplayAgent.Recording.load(folder);
        var flow = new TryTask(repo, new FakeAgent(), trial -> temp.resolve("r"), Clock.systemUTC());
        var replayed = flow.withAgent(new ReplayAgent(recording)).run(request(recording.source()));

        assertThat(replayed.trial().result().outcome()).isEqualTo(AgentPort.Outcome.FAILED);
        assertThat(replayed.trial().result().failure()).contains("não se aplica");
    }

    private static TryTask.Request request(RepoPort.Source source) {
        return new TryTask.Request(source, "Crie GET /version", ProtectedPaths.of(List.of("AGENTS.md")), "modelo",
                Duration.ofMinutes(1));
    }
}
