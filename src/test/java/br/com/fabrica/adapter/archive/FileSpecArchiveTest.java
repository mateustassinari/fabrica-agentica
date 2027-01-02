package br.com.fabrica.adapter.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import br.com.fabrica.application.port.SpecArchive;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.RunId;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSpecArchiveTest {

    @TempDir
    private Path temp;

    private final RunId id = RunId.random();

    @Test
    void interviewShowsWhatThePersonDidNotKnow() {
        var question = new Question("Pode repetir?", "não");

        Path file = new FileSpecArchive(temp).saveInterview(id, "quero 100% das categorias",
                List.of(new Answer(question, "pode"), new Answer(question, "")));

        assertThat(file).isEqualTo(temp.resolve(id.toString()).resolve("interview.md"));
        assertThat(file).content().contains("quero 100% das categorias", "1. Pode repetir?", "Sugestão: não",
                "Resposta: pode", "Resposta: não soube responder");
    }

    /** A pessoa pode ter corrigido a spec à mão: a reescrita é outro arquivo. */
    @Test
    void everyVersionIsANewFileAndTheLastOneCounts() throws IOException {
        var archive = new FileSpecArchive(temp);
        assertThat(archive.latest(id)).isEmpty();

        Path first = archive.saveSpec(id, "primeira");
        Files.writeString(first, "primeira, editada");
        assertThat(archive.latest(id)).contains(new SpecArchive.Saved(first, "primeira, editada"));
        Path second = archive.saveSpec(id, "segunda");

        assertThat(first).hasFileName("spec.md").hasContent("primeira, editada");
        assertThat(second).hasFileName("spec-2.md");
        assertThat(archive.latest(id)).contains(new SpecArchive.Saved(second, "segunda"));
    }

    @Test
    void invalidDraftIsNeverTheSpec() {
        var archive = new FileSpecArchive(temp);

        assertThat(archive.saveDraft(id, "texto")).hasFileName("draft.md");
        assertThat(archive.latest(id)).isEmpty();
    }

    @Test
    void runIsReservedForOneCommandAtATime() {
        var archive = new FileSpecArchive(temp);
        var lock = archive.lock(id);

        assertThatIllegalStateException().isThrownBy(() -> archive.lock(id)).withMessageContaining("Outro comando");
        archive.lock(RunId.random()).close();
        lock.close();
        archive.lock(id).close();
    }
}
