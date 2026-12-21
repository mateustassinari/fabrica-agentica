package br.com.fabrica.adapter.repo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Roda o {@code git} sem a configuração da máquina nem do sistema. Assim, nenhum atalho, hook global,
 * assinatura ou troca de endereço da pessoa muda o resultado, e a cópia sai igual em qualquer máquina.
 */
public final class GitCommand {

    private static final Duration TIMEOUT = Duration.ofMinutes(2);

    /** Data fixa nos commits da cópia: a mesma origem gera o mesmo hash de commit. */
    private static final String FIXED_DATE = "2000-01-01T00:00:00Z";

    private GitCommand() {
    }

    public static String run(Path directory, List<String> arguments) {
        return run(directory, arguments, Map.of());
    }

    /** Roda o comando e devolve a saída. Erro do git vira {@link GitException}, com a mensagem dele. */
    public static String run(Path directory, List<String> arguments, Map<String, String> extraEnvironment) {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(arguments);
        var builder = new ProcessBuilder(command).directory(directory.toFile());
        Map<String, String> environment = builder.environment();
        environment.keySet().removeIf(name -> name.startsWith("GIT_"));
        environment.put("GIT_CONFIG_GLOBAL", "/dev/null");
        environment.put("GIT_CONFIG_NOSYSTEM", "1");
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_AUTHOR_NAME", "fabrica");
        environment.put("GIT_AUTHOR_EMAIL", "fabrica@localhost");
        environment.put("GIT_COMMITTER_NAME", "fabrica");
        environment.put("GIT_COMMITTER_EMAIL", "fabrica@localhost");
        environment.put("GIT_AUTHOR_DATE", FIXED_DATE);
        environment.put("GIT_COMMITTER_DATE", FIXED_DATE);
        environment.putAll(extraEnvironment);
        try {
            Process process = builder.start();
            process.getOutputStream().close();
            CompletableFuture<byte[]> stderr = CompletableFuture.supplyAsync(() -> readAll(process.getErrorStream()));
            byte[] stdout = readAll(process.getInputStream());
            if (!process.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("git demorou demais: " + arguments);
            }
            if (process.exitValue() != 0) {
                String error = new String(stderr.get(), StandardCharsets.UTF_8).strip();
                throw new GitException(arguments, process.exitValue(), error);
            }
            return new String(stdout, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível rodar o git", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrompido enquanto o git rodava", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Falha ao ler a saída do git", e);
        }
    }

    private static byte[] readAll(InputStream stream) {
        try (stream; var buffer = new ByteArrayOutputStream()) {
            stream.transferTo(buffer);
            return buffer.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** O git terminou com erro. A mensagem dele vem junto, para quem rodou o comando entender o porquê. */
    public static final class GitException extends RuntimeException {

        GitException(List<String> arguments, int exitCode, String error) {
            super("git " + String.join(" ", arguments) + " terminou com " + exitCode + ": " + error);
        }
    }
}
