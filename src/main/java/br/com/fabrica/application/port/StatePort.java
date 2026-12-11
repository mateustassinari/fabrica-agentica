package br.com.fabrica.application.port;

import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunEvent;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.Transition;
import java.util.List;
import java.util.Optional;

/** O estado salvo das execuções, que permite continuar depois de uma queda. */
public interface StatePort {

    /** Grava a execução e o evento juntos: ou os dois ficam salvos, ou nenhum. */
    void save(Transition transition);

    Optional<Run> find(RunId id);

    /** Os eventos da execução, do mais antigo ao mais novo. O histórico só cresce. */
    List<RunEvent> events(RunId id);
}
