package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProtectedPathsTest {

    private static boolean protects(String pattern, String path) {
        return ProtectedPaths.of(List.of(pattern)).protects(new WorkspacePath(path));
    }

    @Test
    void singleStarStaysInsideOneFolder() {
        assertThat(protects("docs/*.md", "docs/README.md")).isTrue();
        assertThat(protects("docs/*.md", "docs/adr/0001.md")).isFalse();
    }

    @Test
    void doubleStarCrossesFolders() {
        assertThat(protects(".github/**", ".github/workflows/ci.yml")).isTrue();
        assertThat(protects("**/src/test/**", "src/test/java/ATest.java")).isTrue();
        assertThat(protects("**/src/test/**", "services/queue/src/test/java/ATest.java")).isTrue();
        assertThat(protects("**/src/test/**", "services/queue/src/main/java/A.java")).isFalse();
    }

    @Test
    void exactNameMatchesOnlyThatFile() {
        assertThat(protects("gradlew", "gradlew")).isTrue();
        assertThat(protects("gradlew", "gradlew.bat")).isFalse();
        assertThat(protects("AGENTS.md", "docs/AGENTS.md")).isFalse();
    }

    @Test
    void questionMarkMatchesOneCharacter() {
        assertThat(protects("v?.txt", "v1.txt")).isTrue();
        assertThat(protects("v?.txt", "v10.txt")).isFalse();
    }

    @Test
    void parseIgnoresCommentsAndBlankLines() {
        var paths = ProtectedPaths.parse("""
                # CI
                .github/**

                gradlew   # wrapper
                """);

        assertThat(paths.patterns()).containsExactly(".github/**", "gradlew");
    }

    @Test
    void touchedByKeepsOnlyProtectedFilesInOrder() {
        var paths = ProtectedPaths.of(List.of("gradle/**", "AGENTS.md"));
        var changed = List.of(
                new WorkspacePath("AGENTS.md"),
                new WorkspacePath("src/main/java/A.java"),
                new WorkspacePath("gradle/libs.versions.toml"));

        assertThat(paths.touchedBy(changed))
                .containsExactly(new WorkspacePath("AGENTS.md"), new WorkspacePath("gradle/libs.versions.toml"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/etc/**", "../**", "a/../b", "a//b", "a\\b", "C:/x", "./a", "a/"})
    void rejectsPatternsThatLeaveTheWorkspace(String pattern) {
        assertThatThrownBy(() -> ProtectedPaths.of(List.of(pattern)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
