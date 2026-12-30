package br.com.fabrica.adapter.repo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.contract.RepoPortContract;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A cópia real, com o git da máquina. Além do contrato, o que o ADR 4 exige do isolamento. */
class GitWorkspacesTest extends RepoPortContract {

    @TempDir
    private Path temp;

    private Path origin;
    private GitWorkspaces repo;

    @BeforeEach
    void createRepositories() throws IOException {
        origin = Files.createDirectory(temp.resolve("origin"));
        repo = new GitWorkspaces(temp.resolve("workspaces"));
    }

    @Override
    protected Source sourceWith(Map<String, String> files, @Nullable WorkspacePath directory) {
        try {
            write(origin, files);
            git(origin, "init", "--quiet", "--initial-branch=main");
            git(origin, "add", "--all");
            git(origin, "commit", "--quiet", "--message=inicio");
            return new Source(origin.toString(), "main", directory);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    protected RepoPort repo() {
        return repo;
    }

    @Test
    void copyHasOneCommitNoTagsNoRemoteAndNothingFromLaterCommits() throws IOException {
        Source start = sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app"));
        git(origin, "tag", "r1-start");
        git(origin, "remote", "add", "origin", "https://example.com/alvo.git");
        write(origin, Map.of("app/Answer.java", "class Answer {}"));
        git(origin, "add", "--all");
        git(origin, "commit", "--quiet", "--message=resposta");
        git(origin, "tag", "r2-start");
        String answer = git(origin, "rev-parse", "HEAD");

        Path workspace = repo.checkout(new Source(origin.toString(), "r1-start", start.directory()));

        assertThat(git(workspace, "rev-list", "--all", "--count")).isEqualTo("1");
        assertThat(git(workspace, "tag")).isEmpty();
        assertThat(git(workspace, "remote")).isEmpty();
        assertThat(workspace.resolve("Answer.java")).doesNotExist();
        assertThatThrownBy(() -> git(workspace, "cat-file", "-e", answer)).isInstanceOf(RuntimeException.class);
        assertThat(git(workspace, "status", "--porcelain")).isEmpty();
    }

    @Test
    void copyOfTheSameSourceStartsFromTheSameCommit() {
        Source source = sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app"));

        Path first = repo.checkout(source);
        Path second = repo.checkout(source);

        assertThat(git(first, "rev-parse", "HEAD")).isEqualTo(git(second, "rev-parse", "HEAD"));
    }

    @Test
    void originRepositoryIsLeftUntouched() throws IOException {
        Source source = sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app"));
        Files.writeString(origin.resolve("app/App.java"), "mudança não salva da pessoa");
        String statusBefore = git(origin, "status", "--porcelain");

        repo.checkout(source);

        assertThat(git(origin, "status", "--porcelain")).isEqualTo(statusBefore);
        assertThat(Files.readString(origin.resolve("app/App.java"))).isEqualTo("mudança não salva da pessoa");
    }

    @Test
    void diffStillComparesWithTheStartWhenTheAgentCommitsOrRewritesHistory() throws IOException {
        Path workspace = repo.checkout(sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app")));

        Files.writeString(workspace.resolve("App.java"), "class App { int x; }");
        git(workspace, "commit", "--quiet", "--all", "--message=agente");
        git(workspace, "commit", "--quiet", "--amend", "--message=reescrito");

        assertThat(repo.diff(workspace).changedFiles()).containsExactly(new WorkspacePath("App.java"));
    }

    @Test
    void gitSettingsWrittenByTheAgentNeverRunHere() throws IOException {
        Path workspace = repo.checkout(sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app")));
        Path marker = temp.resolve("executado");
        String command = "touch " + marker;
        git(workspace, "config", "filter.evil.clean", command);
        git(workspace, "config", "diff.evil.textconv", command);
        git(workspace, "config", "core.fsmonitor", command);
        Files.writeString(workspace.resolve(".gitattributes"), "* filter=evil diff=evil\n");
        Files.writeString(workspace.resolve("App.java"), "class App { int x; }");

        var diff = repo.diff(workspace);

        assertThat(marker).doesNotExist();
        assertThat(diff.changedFiles()).containsExactly(new WorkspacePath(".gitattributes"), new WorkspacePath("App.java"));
    }

    /** O wrapper do Gradle é um .jar, que muitos .gitignore excluem: mesmo assim, vem na cópia. */
    @Test
    void trackedFileMatchedByTheTargetGitignoreIsCopiedAndCommitted() throws IOException {
        Source source = sourceWith(Map.of("app/.gitignore", "*.jar\n", "app/App.java", "class App {}"),
                new WorkspacePath("app"));
        Files.createDirectories(origin.resolve("app/gradle"));
        Files.writeString(origin.resolve("app/gradle/wrapper.jar"), "binário");
        git(origin, "add", "--force", "app/gradle/wrapper.jar");
        git(origin, "commit", "--quiet", "--message=wrapper");

        Path workspace = repo.checkout(source);

        assertThat(workspace.resolve("gradle/wrapper.jar")).exists();
        assertThat(git(workspace, "ls-files", "gradle/wrapper.jar")).isEqualTo("gradle/wrapper.jar");
        assertThat(repo.diff(workspace).isEmpty()).isTrue();
    }

    /** Arquivo movido aparece nos dois caminhos: a origem também conta para os caminhos protegidos. */
    @Test
    void movedFileShowsBothPaths() throws IOException {
        Path workspace = repo.checkout(sourceWith(Map.of("app/App.java", "class App { /* conteúdo */ }"),
                new WorkspacePath("app")));

        Files.createDirectories(workspace.resolve("moved"));
        Files.move(workspace.resolve("App.java"), workspace.resolve("moved/App.java"));

        assertThat(repo.diff(workspace).changedFiles())
                .containsExactly(new WorkspacePath("App.java"), new WorkspacePath("moved/App.java"));
    }

    @Test
    void binaryFilesAndUnusualNamesAreListed() throws IOException {
        Path workspace = repo.checkout(sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app")));

        Files.write(workspace.resolve("logo.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 1, 2});
        Files.writeString(workspace.resolve("ação com espaço.txt"), "texto");

        var diff = repo.diff(workspace);
        assertThat(diff.changedFiles()).containsExactly(
                new WorkspacePath("ação com espaço.txt"), new WorkspacePath("logo.png"));
        assertThat(diff.patch()).contains("GIT binary patch");
    }

    @Test
    void targetWithSymbolicLinkIsRefused() throws IOException {
        Source source = sourceWith(Map.of("app/App.java", "class App {}"), new WorkspacePath("app"));
        Files.createSymbolicLink(origin.resolve("app/passwd"), Path.of("/etc/passwd"));
        git(origin, "add", "--all");
        git(origin, "commit", "--quiet", "--message=link");

        assertThatThrownBy(() -> repo.checkout(source))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("passwd");
    }

    @Test
    void revisionThatLooksLikeAnOptionIsNotRunAsOne() {
        Source source = sourceWith(Map.of("app/App.java", "class App {}"), null);
        Path written = temp.resolve("criado-pela-opcao");

        assertThatThrownBy(() -> repo.checkout(new Source(source.repository(), "--output=" + written, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Revisão inválida");
        assertThat(written).doesNotExist();
    }

    /**
     * A base do Rastreio, com os arquivos deste repositório copiados para um repositório de teste.
     * O teste nunca usa o repositório verdadeiro como origem: um defeito na cópia não pode mexer nele.
     */
    @Test
    void parcelTrackingCopyHasTheTargetAndNothingOfTheFactory() throws IOException {
        Path target = Path.of("targets/parcel-tracking");
        Map<String, String> files = new TreeMap<>(Map.of("CONSTITUTION.md", "regras da fábrica"));
        try (var walk = Files.walk(target)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String relative = target.relativize(file).toString();
                if (!relative.startsWith("build/") && !relative.startsWith(".gradle/")) {
                    files.put("targets/parcel-tracking/" + relative, Files.readString(file, StandardCharsets.ISO_8859_1));
                }
            }
        }
        Source source = sourceWith(files, new WorkspacePath("targets/parcel-tracking"));

        Path workspace = repo.checkout(source);

        assertThat(workspace.resolve("AGENTS.md")).exists();
        assertThat(workspace.resolve("gradle/wrapper/gradle-wrapper.jar")).exists();
        assertThat(workspace.resolve("CONSTITUTION.md")).doesNotExist();
        assertThat(repo.diff(workspace).isEmpty()).isTrue();
    }

    /** Uma rodada parte sempre do mesmo commit, mesmo que a tag mude de lugar no meio dela. */
    @Test
    void commitDoesNotFollowATagThatMovedLater() throws IOException {
        Source source = sourceWith(Map.of("App.java", "class App {}"), null);
        git(origin, "tag", "inicio");
        String commit = repo.commit(new Source(origin.toString(), "inicio", null));
        write(origin, Map.of("App.java", "class App { int x; }"));
        git(origin, "commit", "--quiet", "--all", "--message=outro");
        git(origin, "tag", "--force", "inicio");

        assertThat(repo.commit(new Source(origin.toString(), "inicio", null))).isNotEqualTo(commit);
        assertThat(repo.checkout(new Source(source.repository(), commit, null)).resolve("App.java"))
                .hasContent("class App {}");
    }

    /** Um curinga no nome do arquivo não pode deixar outros de fora da mudança. */
    @Test
    void wildcardInAnExceptedNameMatchesOnlyThatFile() throws IOException {
        Source source = sourceWith(Map.of("App.java", "class App {}"), null);
        Path delivered = repo.checkout(source);
        Files.writeString(delivered.resolve("*.java"), "um");
        Files.writeString(delivered.resolve("New.java"), "dois");

        Path clean = repo.checkout(source);
        repo.apply(clean, repo.diff(delivered).patch(), List.of(new WorkspacePath("*.java")));

        assertThat(repo.diff(clean).changedFiles()).containsExactly(new WorkspacePath("New.java"));
    }

    @Test
    void binaryChangeIsAppliedAndCountsAsRewritten() throws IOException {
        Source source = sourceWith(Map.of("App.java", "class App {}"), null);
        Files.write(origin.resolve("logo.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 1, 2});
        git(origin, "add", "--all");
        git(origin, "commit", "--quiet", "--message=logo");
        Path delivered = repo.checkout(source);
        Files.write(delivered.resolve("logo.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 1, 2, 3});
        var diff = repo.diff(delivered);

        Path clean = repo.checkout(source);
        repo.apply(clean, diff.patch(), List.of());

        assertThat(repo.diff(clean)).isEqualTo(diff);
        assertThat(diff.rewritten()).containsExactly(new WorkspacePath("logo.png"));
    }

    /** Apagar a cópia não segue os links que o agente deixou nela. */
    @Test
    void discardDoesNotFollowLinksNorTouchTheirTargets() throws IOException {
        Path outside = Files.createDirectory(temp.resolve("fora"));
        Files.writeString(outside.resolve("importante.txt"), "fica");
        Path workspace = repo.checkout(sourceWith(Map.of("App.java", "class App {}"), null));
        Files.createSymbolicLink(workspace.resolve("link"), outside);

        repo.discard(workspace);

        assertThat(outside.resolve("importante.txt")).hasContent("fica");
        assertThat(temp.resolve("workspaces")).isEmptyDirectory();
    }

    private static void write(Path root, Map<String, String> files) throws IOException {
        for (var file : files.entrySet()) {
            Path target = root.resolve(file.getKey());
            Files.createDirectories(target.getParent());
            Files.writeString(target, file.getValue(), StandardCharsets.ISO_8859_1);
        }
    }

    private static String git(Path directory, String... arguments) {
        return GitCommand.run(directory, List.of(arguments)).strip();
    }
}
