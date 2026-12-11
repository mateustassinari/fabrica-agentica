package br.com.fabrica.fake;

import br.com.fabrica.application.port.SandboxPort;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sandbox sem isolamento: os arquivos são de verdade, na pasta de trabalho, mas nenhum comando é
 * executado. Cada comando devolve, em ordem, o resultado que o teste combinou.
 */
public final class FakeSandbox implements SandboxPort {

    private final Map<List<String>, Deque<ExecResult>> results = new HashMap<>();
    private final List<List<String>> commands = new ArrayList<>();

    public FakeSandbox result(List<String> command, ExecResult result) {
        results.computeIfAbsent(List.copyOf(command), c -> new ArrayDeque<>()).add(result);
        return this;
    }

    /** Os comandos pedidos, em ordem. */
    public List<List<String>> commands() {
        return List.copyOf(commands);
    }

    @Override
    public Session open(Path workspace) {
        return new FakeSession(workspace);
    }

    private final class FakeSession implements Session {

        private final Path workspace;
        private boolean closed;

        private FakeSession(Path workspace) {
            this.workspace = workspace;
        }

        @Override
        public Optional<String> readFile(WorkspacePath path) {
            requireOpen();
            Path file = workspace.resolve(path.value());
            try {
                return Files.exists(file) ? Optional.of(Files.readString(file)) : Optional.empty();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public void writeFile(WorkspacePath path, String content) {
            requireOpen();
            Path file = workspace.resolve(path.value());
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, content);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public ExecResult exec(List<String> command, Duration timeout) {
            requireOpen();
            commands.add(List.copyOf(command));
            var result = results.getOrDefault(command, new ArrayDeque<>()).poll();
            if (result == null) {
                throw new AssertionError("Comando sem resultado combinado: " + command);
            }
            return result;
        }

        @Override
        public void close() {
            closed = true;
        }

        private void requireOpen() {
            if (closed) {
                throw new IllegalStateException("O sandbox já foi fechado");
            }
        }
    }
}
