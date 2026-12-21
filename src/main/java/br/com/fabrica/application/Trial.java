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
 * Uma tentativa: o Builder trabalha uma vez em uma cópia isolada do alvo, sem spec aprovada, sem
 * Verificador e sem correção. Serve para ver as peças conversando antes do fluxo completo.
 *
 * @param protectedTouched caminhos protegidos que o diff alterou (constituição, F7)
 */
public record Trial(RunId id, Instant startedAt, Duration took, RepoPort.Source source, String task,
        Path workspace, AgentPort.Result result, RepoPort.Diff diff, List<WorkspacePath> protectedTouched) {

    public Trial {
        protectedTouched = List.copyOf(protectedTouched);
    }
}
