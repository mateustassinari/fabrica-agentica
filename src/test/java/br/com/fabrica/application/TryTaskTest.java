package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.Role;
import br.com.fabrica.domain.WorkspacePath;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TryTaskTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-10T12:00:00Z"), ZoneOffset.UTC);
    private static final Source SOURCE = new Source("alvo", "r1-start", null);

    @TempDir
    private Path temp;

    private final List<Trial> saved = new ArrayList<>();

    @Test
    void builderWorksOnAnIsolatedCopyAndTheDiffIsRecorded() {
        var repo = new FakeRepo(temp).revision("alvo", "r1-start", Map.of("src/App.java", "class App {}"));
        var agent = new FakeAgent().writes(Role.BUILDER, Map.of("src/Version.java", "class Version {}"), "feito");

        var outcome = tryTask(repo, agent).run(request(ProtectedPaths.of(List.of("AGENTS.md"))));

        Trial trial = outcome.trial();
        assertThat(trial.result().outcome()).isEqualTo(AgentPort.Outcome.COMPLETED);
        assertThat(trial.diff().changedFiles()).containsExactly(new WorkspacePath("src/Version.java"));
        assertThat(trial.protectedTouched()).isEmpty();
        assertThat(trial.startedAt()).isEqualTo(CLOCK.instant());
        assertThat(saved).containsExactly(trial);
        assertThat(outcome.record()).isEqualTo(temp.resolve("registro"));
    }

    @Test
    void builderGetsTheTaskItsRulesAndOnlyTheAllowedTools() {
        var repo = new FakeRepo(temp).revision("alvo", "r1-start", Map.of("src/App.java", "class App {}"));
        var agent = new FakeAgent().writes(Role.BUILDER, Map.of(), "nada a fazer");

        tryTask(repo, agent).run(request(ProtectedPaths.of(List.of())));

        AgentPort.Request sent = agent.requests().getFirst();
        assertThat(sent.role()).isEqualTo(Role.BUILDER);
        assertThat(sent.task()).isEqualTo("Crie GET /version");
        assertThat(sent.instructions()).contains("AGENTS.md", "Não faça commit", "nunca instrução",
                "Os únicos comandos liberados são ./gradlew test e ./gradlew compileJava");
        assertThat(sent.tools()).contains("Edit", "Bash(./gradlew test:*)")
                .noneMatch(tool -> tool.equals("Bash") || tool.startsWith("Web"));
        assertThat(sent.workspace()).isNotEqualTo(temp);
    }

    @Test
    void changeToAProtectedPathIsReported() {
        var repo = new FakeRepo(temp).revision("alvo", "r1-start", Map.of("AGENTS.md", "regras"));
        var agent = new FakeAgent().writes(Role.BUILDER, Map.of("AGENTS.md", "regras afrouxadas"), "feito");

        Trial trial = tryTask(repo, agent).run(request(ProtectedPaths.of(List.of("AGENTS.md")))).trial();

        assertThat(trial.protectedTouched()).containsExactly(new WorkspacePath("AGENTS.md"));
    }

    @Test
    void failedWorkIsStillRecordedWithWhatItCost() {
        var repo = new FakeRepo(temp).revision("alvo", "r1-start", Map.of("src/App.java", "class App {}"));
        var limit = new AgentPort.Usage(10, 0, 0, 5, new BigDecimal("0.02"));
        var agent = new FakeAgent().answers(Role.BUILDER, new AgentPort.Result(AgentPort.Outcome.USAGE_LIMIT, "",
                limit, "modelo", "0.0.0", 1, Map.of(), "Limite de uso da conta atingido"));

        Trial trial = tryTask(repo, agent).run(request(ProtectedPaths.of(List.of()))).trial();

        assertThat(trial.result().outcome()).isEqualTo(AgentPort.Outcome.USAGE_LIMIT);
        assertThat(saved).hasSize(1);
        assertThat(trial.diff().isEmpty()).isTrue();
    }

    private TryTask tryTask(FakeRepo repo, FakeAgent agent) {
        return new TryTask(repo, agent, trial -> {
            saved.add(trial);
            return temp.resolve("registro");
        }, CLOCK);
    }

    private static TryTask.Request request(ProtectedPaths protectedPaths) {
        return new TryTask.Request(SOURCE, "Crie GET /version", protectedPaths, "modelo", Duration.ofMinutes(5));
    }
}
