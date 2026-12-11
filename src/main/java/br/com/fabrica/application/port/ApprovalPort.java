package br.com.fabrica.application.port;

import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.RunId;
import java.util.Optional;

/**
 * A aprovação humana. Pedir não bloqueia: a pessoa pode levar horas, e a execução fica parada no
 * estado salvo, sem processo esperando nem gasto de tokens.
 */
public interface ApprovalPort {

    /** Avisa que há algo para aprovar. */
    void request(RunId runId, Gate gate, ContentHash content);

    /** A última aprovação dada, se houver. Quem chama confere o hash com {@link Approval#covers}. */
    Optional<Approval> find(RunId runId, Gate gate);
}
