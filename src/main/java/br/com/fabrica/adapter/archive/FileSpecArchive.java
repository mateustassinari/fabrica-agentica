package br.com.fabrica.adapter.archive;

import br.com.fabrica.application.port.SpecArchive;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.RunId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Uma pasta por pedido: {@code interview.md} (o pedido e as respostas) e {@code spec.md}, ou
 * {@code draft.md} se o rascunho ficou fora do formato.
 */
public final class FileSpecArchive implements SpecArchive {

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
        return write(id, "interview.md", text.toString());
    }

    @Override
    public Path saveDraft(RunId id, String text, boolean valid) {
        return write(id, valid ? "spec.md" : "draft.md", text);
    }

    private Path write(RunId id, String name, String text) {
        Path folder = root.resolve(id.toString());
        try {
            Files.createDirectories(folder);
            return Files.writeString(folder.resolve(name), text, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível guardar " + name, e);
        }
    }
}
