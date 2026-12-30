package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.AgentPort;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AgentResultTest {

    /** Dentro da pasta, o caminho do passo é relativo. Comandos e nomes parecidos não contam. */
    @Test
    void stepsOutsideTheWorkspaceAreFound() {
        var result = new AgentPort.Result(AgentPort.Outcome.COMPLETED, "", AgentPort.Usage.NONE, "modelo", "0.0.0", 1,
                Map.of(), "", List.of("Read AGENTS.md", "Read /etc/hosts", "Grep ../outra", "Glob ~/segredos",
                        "Write src/App.java", "Edit ..", "Bash ./gradlew test", "Read ..notas.md"), List.of());

        assertThat(result.outsideSteps())
                .containsExactly("Read /etc/hosts", "Grep ../outra", "Glob ~/segredos", "Edit ..");
    }
}
