package br.com.fabrica.application;

import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * O registro de um trabalho do agente em uma cópia isolada do alvo: o pedido, a resposta, o que custou e
 * o que mudou.
 *
 * @param protectedTouched caminhos protegidos que o diff alterou (constituição, F7)
 */
public record Trial(RunId id, Instant startedAt, Duration took, RepoPort.Source source, String task,
        Path workspace, AgentPort.Result result, RepoPort.Diff diff, List<WorkspacePath> protectedTouched) {

    public Trial {
        protectedTouched = List.copyOf(protectedTouched);
    }
}
