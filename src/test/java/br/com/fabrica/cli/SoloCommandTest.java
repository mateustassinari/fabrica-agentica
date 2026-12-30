package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.SoloTask;
import br.com.fabrica.application.Verifier;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.AgentPort.CheckKind;
import br.com.fabrica.application.port.AgentPort.CheckOutcome;
import br.com.fabrica.application.port.AgentPort.CheckRun;
import br.com.fabrica.application.port.BuildPort.BuildOutcome;
import br.com.fabrica.application.port.VerificationArchive;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeBuild;
import br.com.fabrica.fake.FakeRepo;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import picocli.CommandLine;

class SoloCommandTest {

    @TempDir
    private Path temp;

    private final StringWriter output = new StringWriter();
    private FakeBuild build = new FakeBuild().then(BuildOutcome.GREEN);

    @BeforeEach
    void writeConfiguration() throws IOException {
        Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        Files.writeString(temp.resolve("alvo.properties"), """
                protected-paths=protegidos.txt
                after-edit=./gradlew testClasses
                before-finish=./gradlew test
                commands=./gradlew test, ./gradlew build
                verify=./gradlew build
                tests=**/src/test/**
                """);
        Files.writeString(temp.resolve("spec.md"), "- **X-01** regra");
    }

    @Test
    void greenWorkExitsWithZeroAndShowsTheChecks() {
        var agent = agent(CheckOutcome.RETURNED, CheckOutcome.PASSED);

        assertThat(execute(agent, "--max-returns", "2")).isZero();

        assertThat(output.toString()).contains("Verificação no fim: rodou 2 vezes, passou em 1",
                "Voltas por teste vermelho: 1. Terminou verde");
        AgentPort.Checks checks = agent.requests().getFirst().checks();
        assertThat(checks).isEqualTo(new AgentPort.Checks(List.of("./gradlew", "testClasses"),
                List.of("./gradlew", "test"), 2, Duration.ofMinutes(10)));
    }

    @Test
    void redWorkExitsWithOne() {
        build = new FakeBuild().then(BuildOutcome.RED, "AppTest > a(): falhou");

        assertThat(execute(agent(CheckOutcome.RETURNED, CheckOutcome.GAVE_UP))).isEqualTo(1);
        assertThat(output.toString()).contains("Terminou vermelho");
    }

    /** Os testes rápidos passaram, mas quem decide é o build completo na cópia limpa. */
    @Test
    void verifierHasTheLastWord() {
        build = new FakeBuild().then(BuildOutcome.RED, "AppIT > a(): falhou");

        assertThat(execute(agent(CheckOutcome.PASSED))).isEqualTo(1);

        assertThat(output.toString()).contains("Terminou verde", "Verificador: REPROVADO", "AppIT > a(): falhou",
                "verification-1.json");
    }

    @Test
    void machineFailureHasItsOwnExitCode() {
        build = new FakeBuild().then(BuildOutcome.INFRASTRUCTURE, "Docker").then(BuildOutcome.INFRASTRUCTURE, "Docker")
                .then(BuildOutcome.INFRASTRUCTURE, "Docker");

        assertThat(execute(agent(CheckOutcome.PASSED))).isEqualTo(3);
        assertThat(output.toString()).contains("NÃO DEU PARA VERIFICAR");
    }

    @Test
    void unfinishedWorkIsNotVerified() {
        var result = new AgentPort.Result(AgentPort.Outcome.USAGE_LIMIT, "", AgentPort.Usage.NONE, "modelo", "0.0.0", 1,
                Map.of(), "limite");

        assertThat(execute(new FakeAgent().answers(Role.SOLO, result))).isEqualTo(1);

        assertThat(output.toString()).contains("Sem verificação");
        assertThat(build.builtFiles()).isEmpty();
    }

    @Test
    void attemptToLeaveTheWorkspaceIsShown() {
        var result = new AgentPort.Result(AgentPort.Outcome.COMPLETED, "", AgentPort.Usage.NONE, "modelo", "0.0.0", 1,
                Map.of(), "", List.of("Read /etc/hosts"), List.of());

        execute(new FakeAgent().answers(Role.SOLO, result));

        assertThat(output.toString()).contains("tentou sair da pasta de trabalho", "/etc/hosts");
    }

    private static FakeAgent agent(CheckOutcome... finals) {
        var result = new AgentPort.Result(AgentPort.Outcome.COMPLETED, "feito", AgentPort.Usage.NONE, "modelo", "0.0.0",
                1, Map.of(), "").withChecks(List.of(finals).stream()
                        .map(each -> new CheckRun(CheckKind.BEFORE_FINISH, each, Duration.ofSeconds(2))).toList());
        return new FakeAgent().writes(Role.SOLO, Map.of("src/App.java", "class App {}"), result);
    }

    private int execute(FakeAgent agent, String... extra) {
        var repo = new FakeRepo(temp).revision(".", "r1-start", Map.of("AGENTS.md", "regras"));
        var task = new SoloTask(repo, agent, trial -> temp.resolve("registro"), Clock.systemUTC());
        VerificationArchive archive = (trial, verification) -> trial.resolve("verification-1.json");
        var beans = new StaticListableBeanFactory(Map.of("soloTask", task,
                "verifier", new Verifier(repo, build, Clock.systemUTC()), "archive", archive));
        var step = new VerificationStep(beans.getBeanProvider(Verifier.class),
                beans.getBeanProvider(VerificationArchive.class));
        var cli = new CommandLine(new SoloCommand(beans.getBeanProvider(SoloTask.class), step))
                .setOut(new PrintWriter(output));
        String[] args = new String[6 + extra.length];
        System.arraycopy(new String[] {"--target", temp.resolve("alvo.properties").toString(), "--revision",
            "r1-start", "--spec", temp.resolve("spec.md").toString()}, 0, args, 0, 6);
        System.arraycopy(extra, 0, args, 6, extra.length);
        return cli.execute(args);
    }
}
