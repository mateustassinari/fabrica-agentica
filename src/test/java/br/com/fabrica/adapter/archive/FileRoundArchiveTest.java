package br.com.fabrica.adapter.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import br.com.fabrica.application.Attempt;
import br.com.fabrica.application.Attempt.Grade;
import br.com.fabrica.application.port.RoundArchive.Settings;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileRoundArchiveTest {

    private static final Settings SETTINGS = new Settings("abc123", "D1", "modelo", "commit", 12);
    private static final Attempt FAILED = new Attempt(1, Grade.FAILURE, "registro-1", 9, 1_000, new BigDecimal("0.1234"),
            Duration.ofMillis(61_500), 2, List.of("ATest > a(): falhou"));

    @TempDir
    private Path temp;

    @Test
    void attemptsComeBackAsTheyWereSaved() throws IOException {
        var archive = new FileRoundArchive(temp);
        try (var journal = archive.open(SETTINGS)) {
            journal.started(1);
            journal.finished(FAILED, "saída dos testes");
        }

        try (var journal = archive.open(SETTINGS)) {
            assertThat(journal.attempts()).containsExactly(FAILED);
        }
        assertThat(archive.list()).singleElement().satisfies(saved -> {
            assertThat(saved.settings()).isEqualTo(SETTINGS);
            assertThat(saved.attempts()).containsExactly(FAILED);
        });
        assertThat(Files.readString(temp.resolve("abc123/attempt-1-hidden-tests.log"))).isEqualTo("saída dos testes");
    }

    /** Quem fecha a Fábrica no meio não apaga a tentativa: ela aparece como interrompida. */
    @Test
    void attemptThatNeverFinishedStaysVisible() {
        var archive = new FileRoundArchive(temp);
        try (var journal = archive.open(SETTINGS)) {
            journal.started(1);
            journal.finished(FAILED, "");
            journal.started(2);
        }

        try (var journal = archive.open(SETTINGS)) {
            assertThat(journal.attempts()).containsExactly(FAILED, Attempt.interrupted(2));
        }
    }

    @Test
    void onlyOneRoundIsOpenAtATime() {
        var archive = new FileRoundArchive(temp);
        try (var journal = archive.open(SETTINGS)) {
            assertThat(journal.attempts()).isEmpty();
            assertThatIllegalStateException().isThrownBy(
                    () -> archive.open(new Settings("outra", "D2", "modelo", "commit", 1)))
                    .withMessageContaining("em andamento");
        }

        archive.open(SETTINGS).close();
    }

    @Test
    void missingFolderHasNoRounds() {
        assertThat(new FileRoundArchive(temp.resolve("nada")).list()).isEmpty();
    }
}
