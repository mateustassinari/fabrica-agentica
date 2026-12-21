package br.com.fabrica.adapter.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.application.Trial;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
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

/** O registro publicado não leva nada da máquina nem da conta de quem rodou. */
class TrialExportTest {

    private static final String HOME = "/home/pessoa";
    private static final String WORKSPACE = HOME + "/.fabrica/workspaces/workspace-123";

    @TempDir
    private Path temp;

    @Test
    void exportReplacesPersonalPathsAndDropsAccountData() throws IOException {
        var archive = new FileTrialArchive(temp.resolve("trials"), HOME, "pessoa");
        Path saved = archive.save(trial("Pronto: criei " + WORKSPACE + "/src/V.java", List.of(
                "{\"type\":\"system\",\"subtype\":\"init\",\"cwd\":\"" + WORKSPACE + "\",\"session_id\":\"s-1\","
                        + "\"plugins\":[{\"name\":\"plugin-da-conta\"}],\"capabilities\":[\"recurso_interno_v1\"],"
                        + "\"claude_code_version\":\"2.1.354\"}",
                "{\"type\":\"rate_limit_event\",\"rate_limit_info\":{\"utilization\":0.29}}",
                "{\"type\":\"system\",\"subtype\":\"task_summary\",\"text\":\"resumo interno\"}",
                "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"tool_use\",\"name\":\"Read\","
                        + "\"input\":{\"file_path\":\"" + WORKSPACE + "/AGENTS.md\"}}]},\"uuid\":\"u-1\"}",
                "{\"type\":\"user\",\"message\":{\"content\":\"cache em " + HOME + "/.gradle/caches\"}}",
                "{\"type\":\"result\",\"result\":\"ok\",\"credential_expires_at\":\"2027-01-20\",\"modelUsage\":{}}")));

        Path exported = archive.export(saved, temp.resolve("publico"));

        String everything = Files.readString(exported.resolve("trial.json"))
                + Files.readString(exported.resolve("transcript.jsonl")) + Files.readString(exported.resolve("diff.patch"));
        assertThat(everything).doesNotContain(HOME, "pessoa", "s-1", "u-1", "plugin-da-conta", "utilization",
                "resumo interno", "recurso_interno_v1", "credential_expires_at", "modelUsage", "\"environment\"");
        assertThat(everything).contains("/workspace/AGENTS.md", "\"workspace\" : \"/workspace\"", "2.1.354",
                "Pronto: criei /workspace/src/V.java", "cache em ~/.gradle/caches");
        assertThat(Files.readAllLines(exported.resolve("transcript.jsonl"))).hasSize(4);
    }

    /** Se a limpeza deixar passar um dado pessoal, nada é escrito. */
    @Test
    void exportIsRefusedWhenSomethingPersonalRemains() {
        var archive = new FileTrialArchive(temp.resolve("trials"), HOME, "pessoa");
        Path saved = archive.save(trial("Feito pela pessoa no notebook", List.of()));

        assertThatThrownBy(() -> archive.export(saved, temp.resolve("publico")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("pessoa");
        assertThat(temp.resolve("publico")).doesNotExist();
    }

    private static Trial trial(String finalText, List<String> transcript) {
        var usage = new AgentPort.Usage(1, 2, 3, 4, new BigDecimal("0.5"));
        var result = new AgentPort.Result(AgentPort.Outcome.COMPLETED, finalText, usage, "modelo", "2.1.354", 2,
                Map.of("plugins", List.of("plugin-da-conta")), "", List.of("Read AGENTS.md"), transcript);
        return new Trial(RunId.random(), Instant.parse("2027-01-10T12:00:00Z"), Duration.ofSeconds(5),
                new RepoPort.Source(".", "r1-start", new WorkspacePath("targets/parcel-tracking")), "Crie GET /version",
                Path.of(WORKSPACE), result, new RepoPort.Diff(List.of(new WorkspacePath("src/V.java")), "+class V {}\n"),
                List.of());
    }
}
