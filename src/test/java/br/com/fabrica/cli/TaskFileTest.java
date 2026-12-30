package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.fabrica.application.HiddenTests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TaskFileTest {

    @TempDir
    private Path temp;

    private Path task;

    @BeforeEach
    void createTask() throws IOException {
        Path folder = Files.createDirectory(temp.resolve("x1"));
        Files.writeString(folder.resolve("spec.md"), "- **X1-01** regra");
        task = Files.writeString(folder.resolve("task.properties"), """
                name=X1
                revision=v1
                spec=spec.md
                hidden-files=../comum, holdout
                hidden-command=./gradlew integrationTest --tests *HoldoutIT
                hidden-cases=12
                """);
    }

    @Test
    void foldersAreRelativeToTheTaskFile() throws IOException {
        Files.createDirectory(temp.resolve("comum"));
        Files.createDirectory(temp.resolve("x1/holdout"));

        TaskFile loaded = TaskFile.load(task);

        assertThat(loaded).isEqualTo(new TaskFile("X1", "v1", "- **X1-01** regra", new HiddenTests.Suite(
                List.of(temp.resolve("comum"), temp.resolve("x1/holdout")),
                List.of("./gradlew", "integrationTest", "--tests", "*HoldoutIT"), 12)));
    }

    @Test
    void missingFolderIsRefusedBeforeAnyWork() {
        assertThatIllegalArgumentException().isThrownBy(() -> TaskFile.load(task)).withMessageContaining("comum");
    }
}
