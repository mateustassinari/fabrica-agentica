package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.adapter.archive.FileTrialArchive;
import br.com.fabrica.application.Verifier;
import br.com.fabrica.application.port.BuildPort.BuildOutcome;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.application.port.VerificationArchive;
import br.com.fabrica.fake.FakeBuild;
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

class VerifyCommandTest {

    @TempDir
    private Path temp;

    @Test
    void storedWorkIsVerifiedAgainWithoutTheAgent() throws IOException {
        var repo = new FakeRepo(temp).revision("alvo", "v1", Map.of("src/App.java", "class App {}"));
        Path workspace = repo.checkout(new Source("alvo", "v1", null));
        Files.writeString(workspace.resolve("src/App.java"), "class App { int x; }");
        Path trial = Files.createDirectory(temp.resolve("registro"));
        Files.writeString(trial.resolve("diff.patch"), repo.diff(workspace).patch());
        Files.writeString(trial.resolve("trial.json"), """
                {"source": {"repository": "alvo", "revision": "v1", "directory": ""}, "task": "spec",
                 "agent": {"outcome": "COMPLETED"}}
                """);
        Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        Path target = Files.writeString(temp.resolve("alvo.properties"), """
                protected-paths=protegidos.txt
                after-edit=./gradlew testClasses
                before-finish=./gradlew test
                commands=./gradlew test
                verify=./gradlew build
                tests=**/src/test/**
                """);
        var beans = new StaticListableBeanFactory(Map.of(
                "verifier", new Verifier(repo, new FakeBuild().then(BuildOutcome.GREEN), Clock.systemUTC()),
                "archive", new FileTrialArchive(temp)));
        var output = new StringWriter();
        var step = new VerificationStep(beans.getBeanProvider(Verifier.class),
                beans.getBeanProvider(VerificationArchive.class));

        int exit = new CommandLine(new VerifyCommand(step)).setOut(new PrintWriter(output))
                .execute("--target", target.toString(), "--trial", trial.toString());

        assertThat(exit).isZero();
        assertThat(output.toString()).contains("Verificador: APROVADO", "10 testes");
        assertThat(trial.resolve("verification-1.json")).exists();
    }
}
