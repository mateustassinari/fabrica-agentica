package br.com.fabrica.fake;

import br.com.fabrica.application.port.BuildPort;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Build roteirizado: devolve os resultados em ordem e guarda os arquivos que encontrou em cada pasta. */
public final class FakeBuild implements BuildPort {

    private final Deque<BuildRun> results = new ArrayDeque<>();
    private final List<Map<String, String>> builtFiles = new ArrayList<>();

    public FakeBuild then(BuildOutcome outcome, String... problems) {
        return thenTests(outcome, 10, 0, problems);
    }

    /** O mesmo, dizendo quantos testes rodaram e quantos falharam. */
    public FakeBuild thenTests(BuildOutcome outcome, int total, int failed, String... problems) {
        results.add(new BuildRun(outcome, new Tests(total, failed, 0), List.of(problems), Duration.ofSeconds(5), "saída"));
        return this;
    }

    @Override
    public BuildRun run(Path workspace, List<String> command, Duration timeout) {
        var files = new TreeMap<String, String>();
        try (var walk = Files.walk(workspace)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(workspace.relativize(file).toString(), Files.readString(file));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        builtFiles.add(files);
        var result = results.poll();
        if (result == null) {
            throw new AssertionError("Build sem resultado combinado");
        }
        return result;
    }

    /** O que havia na pasta em cada build, em ordem. */
    public List<Map<String, String>> builtFiles() {
        return List.copyOf(builtFiles);
    }
}
