package br.com.fabrica.adapter.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.fabrica.application.Trial;
import br.com.fabrica.application.Verification;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.BuildPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class FileTrialArchiveTest {

    @TempDir
    private Path temp;

    @Test
    void savesTheSummaryAndThePatchInAFolderPerTrial() throws IOException {
        var usage = new AgentPort.Usage(4, 4070, 7082, 368, new BigDecimal("0.00106922"));
        var result = new AgentPort.Result(AgentPort.Outcome.COMPLETED, "feito", usage, "claude-haiku-5-5", "2.1.354",
                2, Map.of("plugins", List.of("exemplo")), "");
        var diff = new RepoPort.Diff(List.of(new WorkspacePath("AGENTS.md"), new WorkspacePath("src/V.java")), "+linha\n");
        var trial = new Trial(RunId.random(), Instant.parse("2027-01-10T12:00:00Z"), Duration.ofSeconds(42),
                new RepoPort.Source(".", "r1-start", new WorkspacePath("targets/parcel-tracking")), "Crie GET /version",
                temp.resolve("workspace"), result, diff, List.of(new WorkspacePath("AGENTS.md")));

        Path folder = new FileTrialArchive(temp.resolve("trials")).save(trial);

        assertThat(folder).isEqualTo(temp.resolve("trials").resolve(trial.id().toString()));
        assertThat(Files.readString(folder.resolve("diff.patch"))).isEqualTo("+linha\n");
        JsonNode json = JsonMapper.builder().build().readTree(Files.readString(folder.resolve("trial.json")));
        assertThat(json.path("agent").path("outcome").asString()).isEqualTo("COMPLETED");
        assertThat(json.path("agent").path("usage").path("totalTokens").asLong()).isEqualTo(4 + 4070 + 7082 + 368);
        assertThat(json.path("agent").path("usage").path("costUsd").decimalValue()).isEqualByComparingTo("0.00106922");
        assertThat(json.path("diff").path("hash").asString()).isEqualTo(diff.hash().hex());
        assertThat(json.path("diff").path("protectedTouched").get(0).asString()).isEqualTo("AGENTS.md");
        assertThat(json.path("source").path("directory").asString()).isEqualTo("targets/parcel-tracking");
        assertThat(json.path("tookSeconds").asLong()).isEqualTo(42);
    }

    @Test
    void everyVerificationIsKeptWithItsBuildLogs() throws IOException {
        Path trial = Files.createDirectory(temp.resolve("registro"));
        Files.writeString(trial.resolve("trial.json"), "{}");
        var red = new BuildPort.BuildRun(BuildPort.BuildOutcome.RED, new BuildPort.Tests(5, 1, 0), List.of("a() falhou"),
                Duration.ofSeconds(30), "saída do build");
        var rejected = new Verification(Verification.Verdict.REJECTED, ContentHash.of("diff"), List.of("O build falhou"),
                List.of(new Verification.Build(Verification.Scope.DELIVERED, red)), Duration.ofSeconds(31));
        var archive = new FileTrialArchive(temp.resolve("trials"));

        Path first = archive.save(trial, rejected);
        Path second = archive.save(trial, rejected);

        assertThat(first).hasFileName("verification-1.json");
        assertThat(second).hasFileName("verification-2.json");
        JsonNode json = JsonMapper.builder().build().readTree(Files.readString(first));
        assertThat(json.path("verdict").asString()).isEqualTo("REJECTED");
        assertThat(json.path("artifact").asString()).isEqualTo(ContentHash.of("diff").hex());
        assertThat(json.path("builds").get(0).path("failedTests").asInt()).isEqualTo(1);
        assertThat(trial.resolve(json.path("builds").get(0).path("log").asString())).hasContent("saída do build");
    }

    @Test
    void folderWithoutATrialIsRefused() {
        var approved = new Verification(Verification.Verdict.APPROVED, ContentHash.of("diff"), List.of(), List.of(),
                Duration.ZERO);

        assertThatIllegalArgumentException().isThrownBy(() -> new FileTrialArchive(temp).save(temp, approved));
    }
}
