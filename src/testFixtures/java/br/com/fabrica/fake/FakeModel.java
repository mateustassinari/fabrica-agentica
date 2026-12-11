package br.com.fabrica.fake;

import br.com.fabrica.application.port.ModelPort;
import br.com.fabrica.domain.Role;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Modelo roteirizado: cada papel responde, em ordem, o que o teste combinou. Sem resposta combinada,
 * falha, para uma chamada a mais nunca passar despercebida.
 */
public final class FakeModel implements ModelPort {

    private final Map<Role, Deque<Reply>> replies = new EnumMap<>(Role.class);
    private final List<Request> requests = new ArrayList<>();

    public FakeModel reply(Role role, String text) {
        return reply(role, text, new Usage(100, 50));
    }

    public FakeModel reply(Role role, String text, Usage usage) {
        replies.computeIfAbsent(role, r -> new ArrayDeque<>()).add(new Reply(text, usage));
        return this;
    }

    @Override
    public Reply call(Request request) {
        requests.add(request);
        var reply = replies.getOrDefault(request.role(), new ArrayDeque<>()).poll();
        if (reply == null) {
            throw new AssertionError("Chamada ao modelo sem resposta combinada para " + request.role());
        }
        return reply;
    }

    /** Tudo o que foi pedido, para conferir o que cada papel viu. */
    public List<Request> requests() {
        return List.copyOf(requests);
    }
}
