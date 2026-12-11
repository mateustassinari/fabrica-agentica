package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorkspacePathTest {

    @ParameterizedTest
    @ValueSource(strings = {"README.md", "src/main/java/App.java", ".github/workflows/ci.yml", "a..b/c"})
    void acceptsPathsInsideTheWorkspace(String path) {
        assertThat(new WorkspacePath(path)).hasToString(path);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", " ", "/etc/passwd", "../fora", "src/../../fora", "src/..", "./a", "a//b", "a/", "C:/x", "..\\fora", "a\0b"})
    void rejectsPathsThatCouldEscape(String path) {
        assertThatThrownBy(() -> new WorkspacePath(path)).isInstanceOf(IllegalArgumentException.class);
    }
}
