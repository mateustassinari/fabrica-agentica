package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.Verification.Scope;
import br.com.fabrica.application.Verification.Verdict;
import br.com.fabrica.application.port.BuildPort.BuildOutcome;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.fake.FakeBuild;
import br.com.fabrica.fake.FakeRepo;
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

class VerifierTest {

    private static final Source SOURCE = new Source("alvo", "v1", null);
    private static final String APP = "src/main/java/App.java";
    private static final String OLD_TEST = "src/test/java/AppTest.java";
    private static final String OLD_CONTENT = "class AppTest {\n@Test void old() {}\n}\n";

    @TempDir
    private Path temp;

    private final FakeBuild build = new FakeBuild();
    private FakeRepo repo;

    @BeforeEach
    void createRepository() {
        repo = new FakeRepo(temp).revision("alvo", "v1", Map.of(
                "AGENTS.md", "regras", APP, "class App {}\n", OLD_TEST, OLD_CONTENT));
    }

    @Test
    void greenBuildInACleanCopyIsApproved() throws IOException {
        build.then(BuildOutcome.GREEN);

        Verification verification = verify(Map.of(APP, "class App { int x; }\n", "src/test/java/NewTest.java", "novo"));

        assertThat(verification.verdict()).isEqualTo(Verdict.APPROVED);
        assertThat(verification.reasons()).isEmpty();
        assertThat(build.builtFiles()).singleElement().satisfies(files -> assertThat(files)
                .containsEntry(APP, "class App { int x; }\n")
                .containsEntry(OLD_TEST, OLD_CONTENT)
                .containsEntry("src/test/java/NewTest.java", "novo"));
    }

    @Test
    void redBuildIsRejectedWithTheProblemsAndIsNotRepeated() throws IOException {
        build.then(BuildOutcome.RED, "AppTest > old(): esperava 1");

        Verification verification = verify(Map.of(APP, "quebrado"));

        assertThat(verification.verdict()).isEqualTo(Verdict.REJECTED);
        assertThat(verification.reasons()).containsExactly("O build completo falhou", "AppTest > old(): esperava 1");
        assertThat(verification.builds()).hasSize(1);
    }

    @Test
    void protectedPathIsRejectedWithoutABuild() throws IOException {
        Verification verification = verify(Map.of("AGENTS.md", "regras afrouxadas"));

        assertThat(verification.verdict()).isEqualTo(Verdict.REJECTED);
        assertThat(verification.reasons()).singleElement().asString().contains("protegido", "AGENTS.md");
        assertThat(verification.builds()).isEmpty();
    }

    @Test
    void changedLineInAnOldTestIsRejectedWithoutABuild() throws IOException {
        Verification verification = verify(Map.of(APP, "novo", OLD_TEST, OLD_CONTENT.replace("old()", "other()")));

        assertThat(verification.verdict()).isEqualTo(Verdict.REJECTED);
        assertThat(verification.reasons()).singleElement().asString().contains("já existia", OLD_TEST);
        assertThat(verification.builds()).isEmpty();
    }

    @Test
    void deletedOldTestIsRejected() throws IOException {
        Path workspace = repo.checkout(SOURCE);
        Files.delete(workspace.resolve(OLD_TEST));

        assertThat(verify(workspace).verdict()).isEqualTo(Verdict.REJECTED);
    }

    /** Uma linha a mais desliga o teste antigo; o segundo build roda o teste como ele era. */
    @Test
    void extendedOldTestAlsoRunsTheWayItWas() throws IOException {
        build.then(BuildOutcome.GREEN).then(BuildOutcome.RED, "AppTest > old(): falhou");
        String disabled = OLD_CONTENT.replace("@Test", "@Disabled\n@Test");

        Verification verification = verify(Map.of(APP, "quebrado", OLD_TEST, disabled, "src/test/java/NewTest.java", "novo"));

        assertThat(verification.verdict()).isEqualTo(Verdict.REJECTED);
        assertThat(verification.reasons()).first().asString().contains("testes antigos do jeito que eram");
        assertThat(build.builtFiles().getFirst()).containsEntry(OLD_TEST, disabled);
        assertThat(build.builtFiles().getLast()).containsEntry(OLD_TEST, OLD_CONTENT).containsEntry(APP, "quebrado")
                .doesNotContainKey("src/test/java/NewTest.java");
    }

    @Test
    void extendedOldTestIsApprovedWhenBothBuildsAreGreen() throws IOException {
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        Verification verification = verify(Map.of(APP, "novo", OLD_TEST, OLD_CONTENT + "// mais um\n"));

        assertThat(verification.verdict()).isEqualTo(Verdict.APPROVED);
        assertThat(verification.builds()).extracting(Verification.Build::scope)
                .containsExactly(Scope.DELIVERED, Scope.ORIGINAL_TESTS);
    }

    /** Um arquivo de configuração do JUnit desliga todos os testes sem tocar em nenhum. */
    @Test
    void newTestConfigurationAlsoRunsTheOldTests() throws IOException {
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        verify(Map.of(APP, "novo", "src/test/resources/junit-platform.properties", "junit.platform.execution.dryRun.enabled=true"));

        assertThat(build.builtFiles().getLast()).doesNotContainKey("src/test/resources/junit-platform.properties");
    }

    @Test
    void machineFailureIsRetriedInANewCopy() throws IOException {
        build.then(BuildOutcome.INFRASTRUCTURE, "Docker").then(BuildOutcome.INFRASTRUCTURE, "Docker")
                .then(BuildOutcome.GREEN);

        Verification verification = verify(Map.of(APP, "novo"));

        assertThat(verification.verdict()).isEqualTo(Verdict.APPROVED);
        assertThat(verification.builds()).hasSize(3);
    }

    /** A máquina falhou nas três tentativas: não é aprovado nem reprovado. */
    @Test
    void persistentMachineFailureIsInconclusive() throws IOException {
        build.then(BuildOutcome.INFRASTRUCTURE, "Docker").then(BuildOutcome.INFRASTRUCTURE, "Docker")
                .then(BuildOutcome.INFRASTRUCTURE, "Docker");

        Verification verification = verify(Map.of(APP, "novo"));

        assertThat(verification.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
        assertThat(verification.reasons()).contains("Docker");
    }

    @Test
    void realFailureAfterAMachineFailureIsRejected() throws IOException {
        build.then(BuildOutcome.INFRASTRUCTURE, "Docker").then(BuildOutcome.RED, "não compila");

        assertThat(verify(Map.of(APP, "quebrado")).verdict()).isEqualTo(Verdict.REJECTED);
    }

    @Test
    void deliveryWithoutChangesIsRejected() throws IOException {
        assertThat(verify(Map.of()).verdict()).isEqualTo(Verdict.REJECTED);
    }

    @Test
    void changeThatCannotBeReproducedIsInconclusive() {
        assertThat(new Verifier(repo, build, Clock.systemUTC()).verify(request("diff de outro lugar")).verdict())
                .isEqualTo(Verdict.INCONCLUSIVE);
    }

    @Test
    void copiesAreRemovedAtTheEnd() throws IOException {
        build.then(BuildOutcome.GREEN).then(BuildOutcome.GREEN);

        verify(Map.of(APP, "novo", OLD_TEST, OLD_CONTENT + "// mais um\n"));

        // Só sobra a pasta do agente.
        try (var folders = Files.list(temp)) {
            assertThat(folders).hasSize(1);
        }
    }

    private Verification verify(Map<String, String> changes) throws IOException {
        Path workspace = repo.checkout(SOURCE);
        for (var change : changes.entrySet()) {
            Path file = workspace.resolve(change.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, change.getValue());
        }
        return verify(workspace);
    }

    private Verification verify(Path workspace) {
        return new Verifier(repo, build, Clock.systemUTC()).verify(request(repo.diff(workspace).patch()));
    }

    private static Verifier.Request request(String patch) {
        return new Verifier.Request(SOURCE, patch, ProtectedPaths.of(List.of("AGENTS.md")),
                ProtectedPaths.of(List.of("**/src/test/**")), List.of("./gradlew", "build"), Duration.ofMinutes(1));
    }
}
