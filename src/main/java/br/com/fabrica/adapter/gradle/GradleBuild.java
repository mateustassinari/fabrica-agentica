package br.com.fabrica.adapter.gradle;

import br.com.fabrica.application.port.BuildPort;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Roda o build do alvo como um processo da máquina e lê os relatórios de teste que o Gradle deixa.
 *
 * <p>O build executa código escrito pelo agente, ainda sem isolamento: o sandbox em container é que vai
 * fechar esse caminho (constituição, F6). Até lá, nenhuma variável de ambiente além das listadas passa,
 * e a chave da API não está entre elas.
 */
public final class GradleBuild implements BuildPort {

    private static final List<String> INHERITED = List.of("PATH", "HOME", "LANG", "LC_ALL", "USER", "TMPDIR",
            "JAVA_HOME", "GRADLE_USER_HOME", "DOCKER_HOST");

    /**
     * Mensagens de falha da máquina. A lista é curta de propósito: na dúvida, o vermelho é do código.
     * Um teste pode imitar uma delas, mas só ganha novas tentativas e um "não deu para verificar".
     */
    private static final List<String> MACHINE_FAILURES = List.of(
            "Could not find a valid Docker environment",
            "Previous attempts to find a Docker environment failed",
            "Cannot connect to the Docker daemon",
            "Could not connect to Ryuk",
            "Can't get Docker image",
            "Container startup failed for image",
            "Could not GET '",
            "Could not HEAD '",
            "Gradle build daemon disappeared unexpectedly",
            "insufficient memory for the Java Runtime Environment",
            "No space left on device");

    private static final int MAX_LOG_BYTES = 1_000_000;
    private static final int MAX_PROBLEMS = 20;

    @Override
    public BuildRun run(Path workspace, List<String> command, Duration timeout) {
        long start = System.nanoTime();
        try {
            // A saída vai para um arquivo: um processo que sobrar aberto não prende a leitura.
            Path output = Files.createTempFile("fabrica-build-", ".log");
            try {
                Integer exitCode = execute(workspace, command, timeout, output);
                Duration took = Duration.ofNanos(System.nanoTime() - start);
                return result(workspace, exitCode, timeout, took, tail(output));
            } finally {
                Files.deleteIfExists(output);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível rodar o build", e);
        }
    }

    /** O código de saída, ou {@code null} se o tempo acabou. */
    private static @Nullable Integer execute(Path workspace, List<String> command,
            Duration timeout, Path output) throws IOException {
        var builder = new ProcessBuilder(command).directory(workspace.toFile())
                .redirectErrorStream(true).redirectOutput(output.toFile());
        Map<String, String> machine = Map.copyOf(builder.environment());
        builder.environment().clear();
        INHERITED.stream().filter(machine::containsKey)
                .forEach(name -> builder.environment().put(name, machine.getOrDefault(name, "")));
        Process process = builder.start();
        try {
            process.getOutputStream().close();
            return process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS) ? process.exitValue() : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrompido enquanto o build rodava", e);
        } finally {
            List<ProcessHandle> children = process.descendants().toList();
            process.destroyForcibly();
            children.forEach(ProcessHandle::destroyForcibly);
        }
    }

    private static BuildRun result(Path workspace, @Nullable Integer exitCode,
            Duration timeout, Duration took, String log) throws IOException {
        TestReports reports = TestReports.read(workspace);
        if (exitCode == null) {
            return new BuildRun(BuildOutcome.RED, reports.tests(),
                    List.of("O build passou do tempo máximo de " + timeout.toSeconds() + " s"), took, log);
        }
        if (exitCode == 0) {
            return new BuildRun(BuildOutcome.GREEN, reports.tests(), List.of(), took, log);
        }
        List<String> machine = MACHINE_FAILURES.stream()
                .filter(message -> log.contains(message) || reports.mentions(message)).toList();
        if (!machine.isEmpty()) {
            return new BuildRun(BuildOutcome.INFRASTRUCTURE, reports.tests(), machine, took, log);
        }
        List<String> problems = reports.failures().isEmpty() ? whatWentWrong(log) : reports.failures();
        String folder = workspace.toAbsolutePath() + "/";
        return new BuildRun(BuildOutcome.RED, reports.tests(),
                problems.stream().limit(MAX_PROBLEMS).map(line -> line.replace(folder, "")).toList(), took, log);
    }

    /** O resumo do Gradle, que traz o erro de compilação. Sem ele, o fim da saída. */
    private static List<String> whatWentWrong(String log) {
        List<String> lines = log.lines().filter(line -> !line.isBlank()).toList();
        int start = lines.indexOf("* What went wrong:");
        Stream<String> summary = start >= 0
                ? lines.stream().skip(start + 1L).takeWhile(line -> !line.startsWith("* "))
                : lines.stream().skip(Math.max(0, lines.size() - MAX_PROBLEMS));
        return summary.map(String::strip).toList();
    }

    private static String tail(Path file) throws IOException {
        try (var reader = new RandomAccessFile(file.toFile(), "r")) {
            byte[] bytes = new byte[(int) Math.min(MAX_LOG_BYTES, reader.length())];
            reader.seek(reader.length() - bytes.length);
            reader.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
