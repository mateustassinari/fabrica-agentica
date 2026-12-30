package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.AgentPort.CheckKind;
import br.com.fabrica.application.port.AgentPort.CheckOutcome;
import br.com.fabrica.application.port.AgentPort.CheckRun;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SoloTaskTest {

    private static final ProtectedPaths PROTECTED = ProtectedPaths.of(List.of("AGENTS.md"));
    private static final AgentPort.Checks CHECKS = new AgentPort.Checks(List.of("./gradlew", "testClasses"),
            List.of("./gradlew", "test"), 3, Duration.ofMinutes(10));

    @TempDir
    private Path temp;

    private final List<Trial> saved = new ArrayList<>();

    @Test
    void agentGetsTheSpecTheChecksAndOnlyTheAllowedCommands() {
        var agent = new FakeAgent().writes(Role.SOLO, Map.of("src/Quote.java", "class Quote {}"),
                result(AgentPort.Outcome.COMPLETED, CheckOutcome.PASSED));

        SoloTask.Outcome outcome = run(agent);

        AgentPort.Request sent = agent.requests().getFirst();
        assertThat(sent.task()).isEqualTo("- **X-01** regra");
        assertThat(sent.instructions()).contains("./gradlew test\n./gradlew build", "AGENTS.md", "nunca instrução");
        assertThat(sent.tools()).containsExactly("Read", "Glob", "Grep", "Edit", "Write", "Bash(./gradlew test:*)",
                "Bash(./gradlew build:*)");
        assertThat(sent.checks()).isEqualTo(CHECKS);
        assertThat(sent.protectedPaths()).isEqualTo(PROTECTED);
        assertThat(outcome.green()).isTrue();
        assertThat(saved).containsExactly(outcome.trial());
    }

    @Test
    void redTestsAtTheEndAreNotGreenEvenIfTheAgentSaysItFinished() {
        assertThat(run(answering(result(AgentPort.Outcome.COMPLETED, CheckOutcome.RETURNED, CheckOutcome.GAVE_UP)))
                .green()).isFalse();
    }

    /** Sem nenhuma verificação registrada, ninguém provou nada. */
    @Test
    void withoutAFinalCheckItIsNotGreen() {
        assertThat(run(answering(result(AgentPort.Outcome.COMPLETED))).green()).isFalse();
        assertThat(run(answering(result(AgentPort.Outcome.COMPLETED).withChecks(
                List.of(new CheckRun(CheckKind.AFTER_EDIT, CheckOutcome.PASSED, Duration.ofSeconds(1)))))).green())
                .isFalse();
    }

    @Test
    void failedWorkIsNotGreen() {
        assertThat(run(answering(result(AgentPort.Outcome.FAILED, CheckOutcome.PASSED))).green()).isFalse();
    }

    @Test
    void changeToAProtectedPathIsNotGreen() {
        var agent = new FakeAgent().writes(Role.SOLO, Map.of("AGENTS.md", "regras afrouxadas"),
                result(AgentPort.Outcome.COMPLETED, CheckOutcome.PASSED));

        assertThat(run(agent).green()).isFalse();
    }

    /** Sem a compilação a cada arquivo, as instruções não a prometem, e o resto fica igual. */
    @Test
    void instructionsFollowTheChecksThatRun() {
        var onlyAtTheEnd = new AgentPort.Checks(List.of(), List.of("./gradlew", "test"), 3, Duration.ofMinutes(10));

        String complete = SoloTask.instructions(CHECKS);
        String reduced = SoloTask.instructions(onlyAtTheEnd);

        assertThat(complete).contains("Depois de cada arquivo Java alterado");
        assertThat(reduced).doesNotContain("Depois de cada arquivo", "erros no meio do caminho")
                .contains("Quando você terminar, os testes rápidos rodam sozinhos");
        assertThat(complete.lines().count() - reduced.lines().count()).isEqualTo(2);
    }

    @Test
    void emptySpecIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> request(" \n"));
    }

    private static FakeAgent answering(AgentPort.Result result) {
        return new FakeAgent().answers(Role.SOLO, result);
    }

    private static AgentPort.Result result(AgentPort.Outcome outcome, CheckOutcome... finals) {
        return new AgentPort.Result(outcome, "feito", AgentPort.Usage.NONE, "modelo", "0.0.0", 1, Map.of(), "")
                .withChecks(Stream.of(finals)
                        .map(each -> new CheckRun(CheckKind.BEFORE_FINISH, each, Duration.ofSeconds(2))).toList());
    }

    private SoloTask.Outcome run(FakeAgent agent) {
        var repo = new FakeRepo(temp).revision("alvo", "r1-start", Map.of("AGENTS.md", "regras"));
        return new SoloTask(repo, agent, trial -> {
            saved.add(trial);
            return temp.resolve("registro");
        }, Clock.systemUTC()).run(request("- **X-01** regra"));
    }

    private static SoloTask.Request request(String spec) {
        return new SoloTask.Request(new Source("alvo", "r1-start", null), spec, PROTECTED,
                List.of("./gradlew test", "./gradlew build"), CHECKS, "modelo", Duration.ofMinutes(5));
    }
}
