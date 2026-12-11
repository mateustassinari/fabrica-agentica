package br.com.fabrica.fake;

import br.com.fabrica.application.port.TelemetryPort;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/** Guarda os trechos na ordem em que terminam, com o nome do trecho pai. */
public final class InMemoryTelemetry implements TelemetryPort {

    private final Deque<String> open = new ArrayDeque<>();
    private final List<FinishedSpan> finished = new ArrayList<>();

    @Override
    public Span start(String name, Map<String, String> attributes) {
        var span = new FakeSpan(name, open.peek(), attributes);
        open.push(name);
        return span;
    }

    public List<FinishedSpan> finished() {
        return List.copyOf(finished);
    }

    /** Um trecho encerrado; {@code parent} e {@code failure} são nulos quando não existem. */
    public record FinishedSpan(
            String name, @Nullable String parent, Map<String, String> attributes, @Nullable String failure) {
    }

    private final class FakeSpan implements Span {

        private final String name;
        private final @Nullable String parent;
        private final Map<String, String> attributes;
        private @Nullable String failure;

        private FakeSpan(String name, @Nullable String parent, Map<String, String> attributes) {
            this.name = name;
            this.parent = parent;
            this.attributes = new TreeMap<>(attributes);
        }

        @Override
        public void attribute(String key, String value) {
            attributes.put(key, value);
        }

        @Override
        public void fail(String reason) {
            failure = reason;
        }

        @Override
        public void close() {
            open.pop();
            finished.add(new FinishedSpan(name, parent, Map.copyOf(attributes), failure));
        }
    }
}
