package br.com.fabrica.adapter.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.BuildPort.BuildOutcome;
import br.com.fabrica.application.port.BuildPort.BuildRun;
import br.com.fabrica.application.port.BuildPort.Tests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O build é um script do teste: escreve os relatórios que o Gradle escreveria e termina com o código pedido. */
class GradleBuildTest {

    private static final String PASSED = "<testcase name=\"a()\" classname=\"br.com.ATest\"/>";

    @TempDir
    private Path workspace;

    @Test
    void exitCodeZeroIsGreenAndTestsAreCounted() throws IOException {
        report("test", PASSED + "<testcase name=\"b()\" classname=\"br.com.ATest\"><skipped/></testcase>");
        report("integrationTest", PASSED);

        BuildRun run = run("echo tudo certo; exit 0");

        assertThat(run.outcome()).isEqualTo(BuildOutcome.GREEN);
        assertThat(run.tests()).isEqualTo(new Tests(3, 0, 1));
        assertThat(run.log()).contains("tudo certo");
    }

    @Test
    void failedTestIsRedAndNamed() throws IOException {
        report("test", PASSED + failure("esperava 1&#10;linha 2", "pilha"));

        BuildRun run = run("exit 1");

        assertThat(run.outcome()).isEqualTo(BuildOutcome.RED);
        assertThat(run.tests()).isEqualTo(new Tests(2, 1, 0));
        assertThat(run.problems()).containsExactly("BTest > b(): esperava 1");
    }

    /** A primeira linha de uma falha do Spring é enorme e não diz a causa. */
    @Test
    void deepestCauseIsShownAndLongReasonsAreCut() throws IOException {
        report("a", failure("Failed to load", "pilha\nCaused by: A: meio\n\tat x\n\tCaused by: B: raiz\n"));
        report("b", failure("x".repeat(5_000), "pilha"));

        assertThat(run("exit 1").problems()).satisfiesExactly(
                first -> assertThat(first).isEqualTo("BTest > b(): Caused by: B: raiz"),
                second -> assertThat(second).hasSizeLessThan(400));
    }

    /** O terminal mostra só o nome da exceção: o motivo está no relatório do teste. */
    @Test
    void missingDockerIsAMachineFailure() throws IOException {
        report("integrationTest", failure("Failed to load ApplicationContext",
                "Caused by: java.lang.IllegalStateException: Could not find a valid Docker environment."));

        BuildRun run = run("echo 'There were failing tests'; exit 1");

        assertThat(run.outcome()).isEqualTo(BuildOutcome.INFRASTRUCTURE);
        assertThat(run.problems()).containsExactly("Could not find a valid Docker environment");
    }

    @Test
    void compilationErrorShowsTheGradleSummaryWithoutTheMachineFolder() throws IOException {
        BuildRun run = run("printf '* What went wrong:\\nCompilation failed\\n%s/src/X.java:1: error\\n\\n* Try:\\n> dica\\n' \"$PWD\"; exit 1");

        assertThat(run.outcome()).isEqualTo(BuildOutcome.RED);
        assertThat(run.problems()).containsExactly("Compilation failed", "src/X.java:1: error");
    }

    @Test
    void buildThatNeverEndsIsStoppedAndRed() throws IOException {
        BuildRun run = new GradleBuild().run(workspace, List.of("bash", "-c", "sleep 60 & echo $! > filho; wait"),
                Duration.ofSeconds(1));

        assertThat(run.outcome()).isEqualTo(BuildOutcome.RED);
        assertThat(run.problems()).singleElement().asString().contains("tempo máximo de 1 s");
        long child = Long.parseLong(Files.readString(workspace.resolve("filho")).strip());
        assertThat(ProcessHandle.of(child).map(ProcessHandle::isAlive).orElse(false)).isFalse();
    }

    /** O build roda código do agente: só as variáveis conhecidas passam. */
    @Test
    void onlyListedVariablesReachTheBuild() {
        assertThat(run("env | cut -d= -f1").log().lines())
                .isSubsetOf("PATH", "HOME", "LANG", "LC_ALL", "USER", "TMPDIR", "JAVA_HOME", "GRADLE_USER_HOME",
                        "DOCKER_HOST", "PWD", "OLDPWD", "SHLVL", "_");
    }

    /** Um relatório que tenta ler um arquivo da máquina é ignorado, e o código de saída continua valendo. */
    @Test
    void reportWithExternalEntityIsIgnored() throws IOException {
        Path secret = Files.writeString(workspace.resolve("segredo"), "conteudo-secreto");
        Path folder = Files.createDirectories(workspace.resolve("build/test-results/test"));
        Files.writeString(folder.resolve("TEST-x.xml"), "<!DOCTYPE x [<!ENTITY s SYSTEM \"" + secret.toUri()
                + "\">]><testsuite><testcase name=\"a\" classname=\"A\"><failure message=\"m\">&s;</failure></testcase></testsuite>");

        BuildRun run = run("exit 1");

        assertThat(run.outcome()).isEqualTo(BuildOutcome.RED);
        assertThat(run.toString()).doesNotContain("conteudo-secreto");
    }

    private BuildRun run(String script) {
        return new GradleBuild().run(workspace, List.of("bash", "-c", script), Duration.ofSeconds(30));
    }

    private static String failure(String message, String stack) {
        return "<testcase name=\"b()\" classname=\"br.com.BTest\"><failure message=\"" + message + "\">" + stack
                + "</failure></testcase>";
    }

    private void report(String suite, String cases) throws IOException {
        Path folder = Files.createDirectories(workspace.resolve("modulo/build/test-results/" + suite));
        Files.writeString(folder.resolve("TEST-x.xml"), "<?xml version=\"1.0\"?><testsuite>" + cases + "</testsuite>");
    }
}
