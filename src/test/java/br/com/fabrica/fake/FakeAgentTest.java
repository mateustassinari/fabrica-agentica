package br.com.fabrica.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.application.port.AgentPort.Outcome;
import br.com.fabrica.application.port.AgentPort.Request;
import br.com.fabrica.domain.Role;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FakeAgentTest {

    @TempDir
    private Path workspace;

    @Test
    void writesTheScriptedFilesAndAnswersInOrder() throws IOException {
        var agent = new FakeAgent()
                .writes(Role.BUILDER, Map.of("src/App.java", "class App {}"), "primeira")
                .writes(Role.BUILDER, Map.of(), "segunda");

        assertThat(agent.work(request(Role.BUILDER)).finalText()).isEqualTo("primeira");
        assertThat(agent.work(request(Role.BUILDER)).outcome()).isEqualTo(Outcome.COMPLETED);
        assertThat(Files.readString(workspace.resolve("src/App.java"))).isEqualTo("class App {}");
        assertThat(agent.requests()).hasSize(2);
    }

    @Test
    void workWithoutScriptFails() {
        var agent = new FakeAgent().writes(Role.BUILDER, Map.of(), "só uma");
        agent.work(request(Role.BUILDER));

        assertThatThrownBy(() -> agent.work(request(Role.BUILDER))).isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> agent.work(request(Role.FIXER))).isInstanceOf(AssertionError.class);
    }

    private Request request(Role role) {
        return new Request(role, workspace, "regras", "tarefa", List.of("Read"), "modelo", Duration.ofMinutes(1));
    }
}
