package br.com.fabrica.fake;

import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.domain.Role;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agente roteirizado: cada papel, em ordem, escreve os arquivos combinados na pasta de trabalho e
 * responde o texto combinado. Sem roteiro, falha, para um trabalho a mais nunca passar despercebido.
 */
public final class FakeAgent implements AgentPort {

    private static final Usage SMALL = new Usage(100, 1_000, 5_000, 200, new BigDecimal("0.01"));

    private final Map<Role, Deque<Script>> scripts = new EnumMap<>(Role.class);
    private final List<Request> requests = new ArrayList<>();

    private record Script(Map<String, String> files, Result result) {
    }

    /** O papel escreve estes arquivos e termina com o texto dado. */
    public FakeAgent writes(Role role, Map<String, String> files, String text) {
        var result = new Result(Outcome.COMPLETED, text, SMALL, "modelo-falso", "0.0.0", 1, Map.of(), "");
        return then(role, files, result);
    }

    /** O papel escreve estes arquivos e termina com este resultado. */
    public FakeAgent writes(Role role, Map<String, String> files, Result result) {
        return then(role, files, result);
    }

    /** O papel termina com este resultado, sem mexer em arquivo. */
    public FakeAgent answers(Role role, Result result) {
        return then(role, Map.of(), result);
    }

    private FakeAgent then(Role role, Map<String, String> files, Result result) {
        scripts.computeIfAbsent(role, r -> new ArrayDeque<>()).add(new Script(new LinkedHashMap<>(files), result));
        return this;
    }

    @Override
    public Result work(Request request) {
        requests.add(request);
        var script = scripts.getOrDefault(request.role(), new ArrayDeque<>()).poll();
        if (script == null) {
            throw new AssertionError("Trabalho do agente sem roteiro para " + request.role());
        }
        try {
            for (var file : script.files().entrySet()) {
                Path target = request.workspace().resolve(file.getKey());
                Files.createDirectories(target.getParent());
                Files.writeString(target, file.getValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return script.result();
    }

    /** Tudo o que foi pedido, para conferir o que cada papel recebeu. */
    public List<Request> requests() {
        return List.copyOf(requests);
    }
}
