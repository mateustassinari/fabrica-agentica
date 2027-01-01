package br.com.fabrica.adapter.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.RunId;
import java.io.UncheckedIOException;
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

    /** A pessoa pode ter corrigido a spec à mão. */
    @Test
    void savedSpecIsNeverOverwritten() {
        var archive = new FileSpecArchive(temp);
        Path spec = archive.saveDraft(id, "primeira", true);

        assertThatThrownBy(() -> archive.saveDraft(id, "segunda", true)).isInstanceOf(UncheckedIOException.class);
        assertThat(spec).hasFileName("spec.md").hasContent("primeira");
    }

    @Test
    void invalidDraftHasAnotherName() {
        assertThat(new FileSpecArchive(temp).saveDraft(id, "texto", false)).hasFileName("draft.md");
    }
}
