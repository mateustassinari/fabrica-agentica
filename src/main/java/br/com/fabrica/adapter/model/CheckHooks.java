package br.com.fabrica.adapter.model;

import br.com.fabrica.application.port.AgentPort.CheckKind;
import br.com.fabrica.application.port.AgentPort.CheckOutcome;
import br.com.fabrica.application.port.AgentPort.CheckRun;
import br.com.fabrica.application.port.AgentPort.Checks;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * As verificações automáticas como hooks do Claude Code. O script e o diário ficam em uma pasta
 * temporária, fora da pasta de trabalho: as ferramentas de arquivo do agente não chegam até eles.
 */
final class CheckHooks implements AutoCloseable {

    private static final String SCRIPT = "check.sh";
    private static final String JOURNAL = "journal";

    /** O script interrompe o comando antes disto e devolve o erro ao agente. */
    private static final Duration MARGIN = Duration.ofSeconds(30);

    private final Path folder;
    private final Checks checks;

    private CheckHooks(Path folder, Checks checks) {
        this.folder = folder;
        this.checks = checks;
    }

    static CheckHooks install(Checks checks) throws IOException {
        Path folder = Files.createTempDirectory("fabrica-checks-");
        try (InputStream script = Objects.requireNonNull(CheckHooks.class.getResourceAsStream("/agent/" + SCRIPT))) {
            Files.copy(script, folder.resolve(SCRIPT));
        }
        return new CheckHooks(folder, checks);
    }

    /** O texto do script, que decide quando o agente volta. */
    static String script() {
        try (InputStream script = Objects.requireNonNull(CheckHooks.class.getResourceAsStream("/agent/" + SCRIPT))) {
            return new String(script.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A parte de hooks da configuração. Com {@code args}, nada passa por um shell. */
    Map<String, Object> settings() {
        List<Object> stop = List.of(Map.of(
                "hooks", List.of(hook(CheckKind.BEFORE_FINISH, checks.beforeFinish()))));
        if (checks.afterEdit().isEmpty()) {
            return Map.of("Stop", stop);
        }
        return Map.of(
                "PostToolUse", List.of(Map.of("matcher", "Edit|Write",
                        "hooks", List.of(hook(CheckKind.AFTER_EDIT, checks.afterEdit())))),
                "Stop", stop);
    }

    private Map<String, Object> hook(CheckKind kind, List<String> command) {
        List<String> args = new ArrayList<>(List.of(folder.resolve(SCRIPT).toString(), kind.name(), folder.toString(),
                String.valueOf(checks.maxReturns()), String.valueOf(checks.timeout().toSeconds())));
        args.addAll(command);
        return Map.of("type", "command", "command", "bash", "args", args,
                "timeout", checks.timeout().plus(MARGIN).toSeconds());
    }

    /** O diário, em ordem. */
    List<CheckRun> runs() throws IOException {
        Path journal = folder.resolve(JOURNAL);
        if (!Files.exists(journal)) {
            return List.of();
        }
        List<CheckRun> runs = new ArrayList<>();
        for (String line : Files.readAllLines(journal)) {
            String[] parts = line.split(" ", -1);
            runs.add(new CheckRun(CheckKind.valueOf(parts[0]), CheckOutcome.valueOf(parts[1]),
                    Duration.ofMillis(Long.parseLong(parts[2]))));
        }
        return runs;
    }

    @Override
    public void close() throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }
        Files.delete(folder);
    }
}
