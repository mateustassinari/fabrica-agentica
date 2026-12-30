package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
        assertThat(profile.afterEdit()).isEmpty();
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

    /** O Verificador não reaproveita resultado de build, e conhece os testes que já existem. */
    @Test
    void everyTargetHasACompleteBuildAndItsTestFiles() throws IOException {
        for (String name : List.of("ingressos", "parcel-tracking")) {
            TargetProfile profile = TargetProfile.load(Path.of("config/targets/" + name + ".properties"));

            assertThat(profile.verify()).containsExactly("./gradlew", "build", "--no-build-cache", "--no-daemon");
            assertThat(profile.tests().protects(new WorkspacePath("src/test/java/A.java"))).isTrue();
            assertThat(profile.tests().protects(new WorkspacePath("services/a/src/integrationTest/java/A.java"))).isTrue();
            assertThat(profile.tests().protects(new WorkspacePath("src/main/java/A.java"))).isFalse();
        }
    }

    /** Os dois alvos não pedem (ADR 13), mas outro pode pedir. */
    @Test
    void targetMayAskForCompilationAfterEachFile() throws IOException {
        Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        Path file = Files.writeString(temp.resolve("alvo.properties"), """
                protected-paths=protegidos.txt
                after-edit=./gradlew testClasses
                before-finish=./gradlew test
                commands=./gradlew test
                verify=./gradlew build
                tests=**/src/test/**
                """);

        assertThat(TargetProfile.load(file).afterEdit()).containsExactly("./gradlew", "testClasses");
    }

    @Test
    void missingSettingIsRefusedByName() throws IOException {
        Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        Path file = Files.writeString(temp.resolve("alvo.properties"), "protected-paths=protegidos.txt\nafter-edit=./a\n");

        assertThatIllegalArgumentException().isThrownBy(() -> TargetProfile.load(file))
                .withMessageContaining("before-finish");
    }
}
