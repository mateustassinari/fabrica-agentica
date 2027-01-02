package br.com.fabrica.fake;

import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunEvent;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.Transition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Estado em memória: some quando o teste termina. */
public final class InMemoryState implements StatePort {

    private final Map<RunId, Run> runs = new LinkedHashMap<>();
    private final Map<RunId, List<RunEvent>> events = new HashMap<>();

    @Override
    public void save(Transition transition) {
        Run run = transition.run();
        Run saved = runs.get(run.id());
        if (transition.event().from() != (saved == null ? null : saved.state())) {
            throw new IllegalStateException("A transição não parte do estado gravado da execução " + run.id());
        }
        runs.put(run.id(), run);
        events.computeIfAbsent(run.id(), id -> new ArrayList<>()).add(transition.event());
    }

    @Override
    public Optional<Run> find(RunId id) {
        return Optional.ofNullable(runs.get(id));
    }

    @Override
    public List<Run> all() {
        return List.copyOf(runs.values()).reversed();
    }

    @Override
    public List<RunEvent> events(RunId id) {
        return List.copyOf(events.getOrDefault(id, List.of()));
    }
}
