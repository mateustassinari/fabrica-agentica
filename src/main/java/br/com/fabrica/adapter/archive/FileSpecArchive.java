package br.com.fabrica.adapter.archive;

import br.com.fabrica.application.port.SpecArchive;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.RunId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;

/**
 * Uma pasta por execução: {@code interview.md} (o pedido e as respostas), {@code spec.md} e, a cada vez
 * que ela é reescrita, {@code spec-2.md}, {@code spec-3.md}... Um rascunho fora do formato vira
 * {@code draft.md}.
 */
public final class FileSpecArchive implements SpecArchive {

    private static final String SPEC = "spec";

    private final Path root;

    public FileSpecArchive(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public Path saveInterview(RunId id, String request, List<Answer> answers) {
        var text = new StringBuilder("# Pedido\n\n").append(request.strip()).append("\n\n# Perguntas\n");
        if (answers.isEmpty()) {
            text.append("\nNenhuma.\n");
        }
        int number = 1;
        for (Answer answer : answers) {
            text.append("\n%d. %s%n   - Sugestão: %s%n   - Resposta: %s%n".formatted(number++, answer.question().text(),
                    answer.question().suggestion(), answer.known() ? answer.text() : "não soube responder"));
        }
        try {
            return Files.writeString(folder(id).resolve("interview.md"), text);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível guardar as respostas", e);
        }
    }

    @Override
    public Path saveSpec(RunId id, String text) {
        return writeNext(id, SPEC, text);
    }

    @Override
    public Path saveDraft(RunId id, String text) {
        return writeNext(id, "draft", text);
    }

    @Override
    public Optional<Saved> latest(RunId id) {
        Path folder = root.resolve(id.toString());
        Path last = null;
        for (int version = 1; Files.exists(file(folder, SPEC, version)); version++) {
            last = file(folder, SPEC, version);
        }
        if (last == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Saved(last, Files.readString(last)));
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler " + last, e);
        }
    }

    @Override
    public Lock lock(RunId id) {
        try {
            FileChannel channel = FileChannel.open(folder(id).resolve(".lock"), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE);
            if (!locked(channel)) {
                channel.close();
                throw new IllegalStateException("Outro comando está com a execução " + id);
            }
            // Fechar o arquivo solta a trava; se o processo cair, o sistema faz isso sozinho.
            return () -> {
                try {
                    channel.close();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            };
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível reservar a execução " + id, e);
        }
    }

    private static boolean locked(FileChannel channel) throws IOException {
        try {
            return channel.tryLock() != null;
        } catch (OverlappingFileLockException e) {
            return false;
        }
    }

    private Path writeNext(RunId id, String name, String text) {
        try {
            Path folder = folder(id);
            int version = 1;
            while (Files.exists(file(folder, name, version))) {
                version++;
            }
            return Files.writeString(file(folder, name, version), text, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível guardar a spec", e);
        }
    }

    private static Path file(Path folder, String name, int version) {
        return folder.resolve(version == 1 ? name + ".md" : name + "-" + version + ".md");
    }

    private Path folder(RunId id) throws IOException {
        return Files.createDirectories(root.resolve(id.toString()));
    }
}
