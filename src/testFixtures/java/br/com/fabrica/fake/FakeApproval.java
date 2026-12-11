package br.com.fabrica.fake;

import br.com.fabrica.application.port.ApprovalPort;
import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.RunId;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Aprovador de teste: aprova tudo na hora ou, no modo manual, espera o teste aprovar. */
public final class FakeApproval implements ApprovalPort {

    private final Map<Key, Approval> approvals = new HashMap<>();
    private final boolean automatic;
    private final Clock clock;

    private FakeApproval(boolean automatic, Clock clock) {
        this.automatic = automatic;
        this.clock = clock;
    }

    public static FakeApproval automatic(Clock clock) {
        return new FakeApproval(true, clock);
    }

    public static FakeApproval manual(Clock clock) {
        return new FakeApproval(false, clock);
    }

    @Override
    public void request(RunId runId, Gate gate, ContentHash content) {
        if (automatic) {
            approve(runId, gate, content);
        }
    }

    /** Faz o papel da pessoa. */
    public void approve(RunId runId, Gate gate, ContentHash content) {
        approvals.put(new Key(runId, gate), new Approval(gate, content, "teste", clock.instant()));
    }

    @Override
    public Optional<Approval> find(RunId runId, Gate gate) {
        return Optional.ofNullable(approvals.get(new Key(runId, gate)));
    }

    private record Key(RunId runId, Gate gate) {
    }
}
