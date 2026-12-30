package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TargetProfileTest {

    @TempDir
    private Path temp;

    @Test
    void newSystemProfileIsComplete() throws IOException {
        TargetProfile profile = TargetProfile.load(Path.of("config/targets/parcel-tracking.properties"));

        assertThat(profile.directory()).isEqualTo(new WorkspacePath("targets/parcel-tracking"));
        assertThat(profile.protectedPaths().patterns()).contains("AGENTS.md", "build.gradle.kts");
        assertThat(profile.afterEdit()).containsExactly("./gradlew", "testClasses");
        assertThat(profile.beforeFinish()).startsWith("./gradlew", "test");
        assertThat(profile.commands()).contains("./gradlew test", "./gradlew build")
                .allMatch(command -> command.startsWith("./gradlew "));
    }

    /** O repositório inteiro vai para o agente, mas só o módulo da tarefa pode mudar. */
    @Test
    void existingSystemProfileIsComplete() throws IOException {
        TargetProfile profile = TargetProfile.load(Path.of("config/targets/ingressos.properties"));

        assertThat(profile.directory()).isNull();
        assertThat(profile.protectedPaths().patterns()).contains("services/inventory/**", "services/demo/**");
        assertThat(profile.commands()).allMatch(command -> command.startsWith("./gradlew :services:principal:"));
    }

    @Test
    void missingSettingIsRefusedByName() throws IOException {
        Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        Path file = Files.writeString(temp.resolve("alvo.properties"), "protected-paths=protegidos.txt\nafter-edit=./a\n");

        assertThatIllegalArgumentException().isThrownBy(() -> TargetProfile.load(file))
                .withMessageContaining("before-finish");
    }
}
