package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import br.com.fabrica.adapter.archive.FileRoundArchive;
import br.com.fabrica.application.Attempt.Grade;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.AgentPort.CheckKind;
import br.com.fabrica.application.port.AgentPort.CheckOutcome;
import br.com.fabrica.application.port.AgentPort.CheckRun;
import br.com.fabrica.application.port.BuildPort.BuildOutcome;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.application.port.RoundArchive;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeBuild;
import br.com.fabrica.fake.FakeRepo;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RoundTest {

    private static final String APP = "src/main/java/App.java";
    private static final String AGENT_TEST = "src/test/java/AgentTest.java";
    private static final String HIDDEN_TEST = "src/test/java/HiddenTest.java";
    private static final Duration TIMEOUT = Duration.ofMinutes(5);

    @TempDir
    private Path temp;

    private final FakeAgent agent = new FakeAgent();
    private final FakeBuild build = new FakeBuild();
    private Path hidden;
    private FakeRepo repo;
    private RoundArchive archive;

    @BeforeEach
    void createTask() throws IOException {
        repo = new FakeRepo(Files.createDirectory(temp.resolve("copias")))
                .revision("alvo", "v1", Map.of(APP, "class App {}"));
        hidden = temp.resolve("escondidos");
        Files.createDirectories(hidden.resolve("src/test/java"));
        Files.writeString(hidden.resolve(HIDDEN_TEST), "escondido");
        archive = new FileRoundArchive(temp.resolve("rodadas"));
    }

    @Test
    void approvedDeliveryThatPassesEveryHiddenTestIsASuccess() {
        agentDelivers();
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        Round.Outcome outcome = run("spec", 1);

        assertThat(outcome.complete()).isTrue();
        assertThat(outcome.attempts()).singleElement().satisfies(attempt -> {
            assertThat(attempt.grade()).isEqualTo(Grade.SUCCESS);
            assertThat(attempt.hiddenPassed()).isEqualTo(10);
            assertThat(attempt.tokens()).isEqualTo(30);
        });
    }

    /** Os testes do agente ficam de fora: só o código dele é conferido, com os testes que ele não viu. */
    @Test
    void hiddenTestsRunWithTheAgentCodeAndWithoutItsTests() {
        agentDelivers();
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        run("spec", 1);

        assertThat(build.builtFiles().getFirst()).containsKey(AGENT_TEST).doesNotContainKey(HIDDEN_TEST);
        assertThat(build.builtFiles().getLast()).containsEntry(HIDDEN_TEST, "escondido")
                .containsEntry(APP, "class App { int x; }").doesNotContainKey(AGENT_TEST);
        assertThat(agent.requests()).allSatisfy(request ->
                assertThat(request.toString()).doesNotContain("escondido", "HiddenTest"));
    }

    /** Tudo ou nada: um teste escondido que falha é um erro, com a contagem ao lado. */
    @Test
    void oneFailedHiddenTestIsAFailure() {
        agentDelivers();
        build.then(BuildOutcome.GREEN).thenTests(BuildOutcome.RED, 10, 1, "HiddenTest > status(): 422");

        Attempt attempt = run("spec", 1).attempts().getFirst();

        assertThat(attempt.grade()).isEqualTo(Grade.FAILURE);
        assertThat(attempt.hiddenPassed()).isEqualTo(9);
        assertThat(attempt.reasons()).containsExactly("HiddenTest > status(): 422");
    }

    @Test
    void deliveryRejectedByTheVerifierIsAFailureWithoutHiddenTests() {
        agentDelivers();
        build.then(BuildOutcome.RED, "não compila");

        assertThat(run("spec", 1).attempts()).singleElement().extracting(Attempt::grade).isEqualTo(Grade.FAILURE);
        assertThat(build.builtFiles()).hasSize(1);
    }

    @Test
    void machineFailureDoesNotCountAndIsRedone() {
        agentDelivers();
        agentDelivers();
        build.then(BuildOutcome.INFRASTRUCTURE).then(BuildOutcome.INFRASTRUCTURE).then(BuildOutcome.INFRASTRUCTURE)
                .then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        assertThat(run("spec", 1).attempts()).extracting(Attempt::grade)
                .containsExactly(Grade.NOT_EVALUATED, Grade.SUCCESS);
    }

    @Test
    void usageLimitStopsTheRoundAndTheSameCommandContinues() {
        agentDelivers();
        agent.answers(Role.SOLO, result(AgentPort.Outcome.USAGE_LIMIT));
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        Round.Outcome stopped = run("spec", 2);

        assertThat(stopped.complete()).isFalse();
        assertThat(stopped.stopped()).contains("limite de uso");

        agentDelivers();
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);
        Round.Outcome continued = run("spec", 2);

        assertThat(continued.complete()).isTrue();
        assertThat(continued.settings()).isEqualTo(stopped.settings());
        assertThat(continued.attempts()).extracting(Attempt::grade)
                .containsExactly(Grade.SUCCESS, Grade.NOT_EVALUATED, Grade.SUCCESS);
    }

    @Test
    void threeFailuresOfTheProgramInARowStopTheRound() {
        for (int i = 0; i < Round.MAX_UNEVALUATED_IN_A_ROW; i++) {
            agent.answers(Role.SOLO, result(AgentPort.Outcome.FAILED));
        }

        Round.Outcome outcome = run("spec", 1);

        assertThat(outcome.complete()).isFalse();
        assertThat(outcome.attempts()).hasSize(3).noneMatch(Attempt::counts);
    }

    /** O agente que gasta todo o tempo errou: isso não é falha da máquina. */
    @Test
    void agentThatRunsOutOfTimeIsAFailure() {
        agent.answers(Role.SOLO, result(AgentPort.Outcome.FAILED));
        var ticking = new TickingClock(TIMEOUT);

        assertThat(round(ticking).run(request("spec", 1, hidden, 10), attempt -> { }).attempts())
                .singleElement().extracting(Attempt::grade).isEqualTo(Grade.FAILURE);
    }

    @Test
    void finishedRoundDoesNothingWhenRepeated() {
        agentDelivers();
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);
        run("spec", 1);

        assertThat(run("spec", 1).attempts()).hasSize(1);
        assertThat(agent.requests()).hasSize(1);
    }

    @Test
    void anyChangeInTheSettingsStartsAnotherRound() throws IOException {
        List<String> ids = new ArrayList<>();
        ids.add(idOf(request("spec", 1, hidden, 10)));
        ids.add(idOf(request("spec com mais uma regra", 1, hidden, 10)));
        Files.writeString(hidden.resolve(HIDDEN_TEST), "escondido e mudado");
        ids.add(idOf(request("spec", 1, hidden, 10)));

        assertThat(ids).doesNotHaveDuplicates();
    }

    /** Pedir mais repetições continua a mesma rodada. */
    @Test
    void numberOfAttemptsIsNotPartOfTheSettings() {
        assertThat(idOf(request("spec", 1, hidden, 10))).isEqualTo(idOf(request("spec", 2, hidden, 10)));
    }

    /** Se menos testes rodarem do que a tarefa diz, um acerto não provaria nada. */
    @Test
    void wrongNumberOfHiddenTestsIsAnErrorInTheTask() {
        agentDelivers();
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        assertThatIllegalStateException().isThrownBy(
                () -> round(Clock.systemUTC()).run(request("spec", 1, hidden, 11), attempt -> { }))
                .withMessageContaining("11");
    }

    private String idOf(Round.Request request) {
        agentDelivers();
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);
        return round(Clock.systemUTC()).run(request, attempt -> { }).settings().id();
    }

    private void agentDelivers() {
        agent.writes(Role.SOLO, Map.of(APP, "class App { int x; }", AGENT_TEST, "teste do agente"),
                result(AgentPort.Outcome.COMPLETED));
    }

    private static AgentPort.Result result(AgentPort.Outcome outcome) {
        return new AgentPort.Result(outcome, "feito", new AgentPort.Usage(10, 0, 0, 20, new BigDecimal("0.10")),
                "modelo", "0.0.0", 1, Map.of(), "").withChecks(List.of(
                        new CheckRun(CheckKind.BEFORE_FINISH, CheckOutcome.PASSED, Duration.ofSeconds(1))));
    }

    private Round.Outcome run(String spec, int times) {
        return round(Clock.systemUTC()).run(request(spec, times, hidden, 10), attempt -> { });
    }

    private Round round(Clock clock) {
        return new Round(new SoloTask(repo, agent, trial -> temp.resolve("registro"), clock),
                new Verifier(repo, build, clock), new HiddenTests(repo, build), repo, agent,
                (trial, verification) -> trial.resolve("verification-1.json"), archive);
    }

    private static Round.Request request(String spec, int times, Path hidden, int cases) {
        var checks = new AgentPort.Checks(List.of("compila"), List.of("testa"), 3, Duration.ofMinutes(1));
        var work = new SoloTask.Request(new Source("alvo", "v1", null), spec, ProtectedPaths.of(List.of("AGENTS.md")),
                List.of("./gradlew test"), checks, "modelo", TIMEOUT);
        return new Round.Request("X1", work, ProtectedPaths.of(List.of("**/src/test/**")), List.of("build"),
                new HiddenTests.Suite(List.of(hidden), List.of("escondidos"), cases), times, Duration.ofMinutes(1));
    }

    /** Cada leitura avança o mesmo tanto. */
    private static final class TickingClock extends Clock {

        private final Duration step;
        private Instant now = Instant.parse("2027-01-10T12:00:00Z");

        TickingClock(Duration step) {
            this.step = step;
        }

        @Override
        public Instant instant() {
            now = now.plus(step);
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
