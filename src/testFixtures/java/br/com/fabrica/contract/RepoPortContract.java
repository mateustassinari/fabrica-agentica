package br.com.fabrica.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O que todo {@link RepoPort} cumpre. Roda no fake e na cópia real, para o fake não prometer demais. */
public abstract class RepoPortContract {

    private static final Map<String, String> FILES = Map.of(
            "README.md", "raiz do repositório",
            "targets/app/build.gradle.kts", "plugins {}",
            "targets/app/src/App.java", "class App {}",
            "targets/app/src/Old.java", "class Old {}",
            "targets/other/Secret.java", "class Secret {}");

    /** Um repositório com estes arquivos, e a origem que aponta para ele. */
    protected abstract Source sourceWith(Map<String, String> files, @Nullable WorkspacePath directory);

    protected abstract RepoPort repo();

    @Test
    void copyHasOnlyTheRequestedFolder() throws IOException {
        Path workspace = repo().checkout(sourceWith(FILES, new WorkspacePath("targets/app")));

        assertThat(Files.readString(workspace.resolve("src/App.java"))).isEqualTo("class App {}");
        assertThat(workspace.resolve("build.gradle.kts")).exists();
        assertThat(workspace.resolve("README.md")).doesNotExist();
        assertThat(workspace.resolve("targets")).doesNotExist();
        assertThat(workspace.resolve("Secret.java")).doesNotExist();
    }

    @Test
    void copyWithoutFolderHasTheWholeRepository() {
        Path workspace = repo().checkout(sourceWith(FILES, null));

        assertThat(workspace.resolve("README.md")).exists();
        assertThat(workspace.resolve("targets/other/Secret.java")).exists();
    }

    @Test
    void freshCopyHasNoChanges() {
        Path workspace = repo().checkout(sourceWith(FILES, new WorkspacePath("targets/app")));

        assertThat(repo().diff(workspace).isEmpty()).isTrue();
    }

    @Test
    void diffListsCreatedChangedAndDeletedFilesInOrder() throws IOException {
        Path workspace = repo().checkout(sourceWith(FILES, new WorkspacePath("targets/app")));

        Files.writeString(workspace.resolve("src/App.java"), "class App { int x; }");
        Files.delete(workspace.resolve("src/Old.java"));
        Files.createDirectories(workspace.resolve("src/main"));
        Files.writeString(workspace.resolve("src/main/New.java"), "class New {}");

        var diff = repo().diff(workspace);
        assertThat(diff.changedFiles()).containsExactly(
                new WorkspacePath("src/App.java"), new WorkspacePath("src/Old.java"),
                new WorkspacePath("src/main/New.java"));
        assertThat(diff.patch()).contains("int x;", "class New {}");
    }

    @Test
    void sameContentGivesTheSameHash() throws IOException {
        Source source = sourceWith(FILES, new WorkspacePath("targets/app"));
        Path first = repo().checkout(source);
        Path second = repo().checkout(source);

        Files.writeString(first.resolve("src/App.java"), "class App { int x; }");
        Files.writeString(second.resolve("src/App.java"), "class App { int x; }");

        assertThat(first).isNotEqualTo(second);
        assertThat(repo().diff(first).hash()).isEqualTo(repo().diff(second).hash());
    }

    @Test
    void copiesDoNotShareFiles() throws IOException {
        Source source = sourceWith(FILES, new WorkspacePath("targets/app"));
        Path first = repo().checkout(source);
        Path second = repo().checkout(source);

        Files.writeString(first.resolve("src/App.java"), "mudou só aqui");

        assertThat(repo().diff(second).isEmpty()).isTrue();
    }

    @Test
    void unknownRevisionOrFolderIsRefused() {
        Source source = sourceWith(FILES, null);

        assertThatThrownBy(() -> repo().checkout(new Source(source.repository(), "nao-existe", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repo().checkout(
                new Source(source.repository(), source.revision(), new WorkspacePath("targets/nada"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void workspaceThatDidNotComeFromACheckoutIsRefused(@TempDir Path other) {
        assertThatThrownBy(() -> repo().diff(other)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void diffTellsExtendedFilesFromRewrittenOnes() throws IOException {
        Path workspace = repo().checkout(sourceWith(Map.of(
                "Extended.java", "one\ntwo\n",
                "Changed.java", "one\ntwo\n",
                "Deleted.java", "one\n"), null));

        Files.writeString(workspace.resolve("Extended.java"), "one\nbetween\ntwo\nend\n");
        Files.writeString(workspace.resolve("Changed.java"), "one\nTWO\n");
        Files.delete(workspace.resolve("Deleted.java"));
        Files.writeString(workspace.resolve("New.java"), "one\n");

        var diff = repo().diff(workspace);
        assertThat(diff.changedFiles()).hasSize(4);
        assertThat(diff.extended()).containsExactly(new WorkspacePath("Extended.java"));
        assertThat(diff.rewritten()).containsExactlyInAnyOrder(
                new WorkspacePath("Changed.java"), new WorkspacePath("Deleted.java"));
    }

    @Test
    void changeAppliedToAFreshCopyGivesTheSameDiff() throws IOException {
        Source source = sourceWith(FILES, new WorkspacePath("targets/app"));
        Path delivered = repo().checkout(source);
        Files.writeString(delivered.resolve("src/App.java"), "class App { int x; }");
        Files.delete(delivered.resolve("src/Old.java"));
        Files.writeString(delivered.resolve("src/New.java"), "class New {}\n");
        var diff = repo().diff(delivered);

        Path clean = repo().checkout(source);
        repo().apply(clean, diff.patch(), List.of());

        assertThat(repo().diff(clean)).isEqualTo(diff);
    }

    @Test
    void exceptedFilesStayAsTheyWere() throws IOException {
        Source source = sourceWith(FILES, new WorkspacePath("targets/app"));
        Path delivered = repo().checkout(source);
        Files.writeString(delivered.resolve("src/App.java"), "class App { int x; }");
        Files.writeString(delivered.resolve("src/Old.java"), "class Old { int x; }");
        Files.writeString(delivered.resolve("src/New.java"), "class New {}");

        Path clean = repo().checkout(source);
        repo().apply(clean, repo().diff(delivered).patch(),
                List.of(new WorkspacePath("src/Old.java"), new WorkspacePath("src/New.java")));

        assertThat(repo().diff(clean).changedFiles()).containsExactly(new WorkspacePath("src/App.java"));
    }

    @Test
    void changeThatDoesNotFitIsRefused() {
        Path workspace = repo().checkout(sourceWith(FILES, null));

        assertThatThrownBy(() -> repo().apply(workspace, "isto não é um diff", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void discardedCopyIsGoneAndOtherFoldersAreRefused(@TempDir Path other) {
        Path workspace = repo().checkout(sourceWith(FILES, null));

        repo().discard(workspace);

        assertThat(workspace).doesNotExist();
        assertThatThrownBy(() -> repo().discard(other)).isInstanceOf(IllegalArgumentException.class);
        assertThat(other).exists();
    }

    @Test
    void addedFilesReplaceTheOnesWithTheSamePath(@TempDir Path folder) throws IOException {
        Path workspace = repo().checkout(sourceWith(FILES, new WorkspacePath("targets/app")));
        Files.createDirectories(folder.resolve("src/deep"));
        Files.writeString(folder.resolve("src/App.java"), "trocado");
        Files.writeString(folder.resolve("src/deep/New.java"), "novo");

        repo().addFiles(workspace, folder);

        assertThat(workspace.resolve("src/App.java")).hasContent("trocado");
        assertThat(workspace.resolve("src/deep/New.java")).hasContent("novo");
        assertThat(workspace.resolve("src/Old.java")).hasContent("class Old {}");
    }

    @Test
    void commitOfARevisionStaysValidAsARevision() {
        Source source = sourceWith(FILES, null);

        String commit = repo().commit(source);

        assertThat(repo().commit(new Source(source.repository(), commit, null))).isEqualTo(commit);
        assertThatThrownBy(() -> repo().commit(new Source(source.repository(), "nao-existe", null)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
