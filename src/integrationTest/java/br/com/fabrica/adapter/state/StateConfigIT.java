package br.com.fabrica.adapter.state;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.StatePort;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** O arquivo fica onde a configuração diz e só aparece quando um comando usa o estado. */
@SpringBootTest
class StateConfigIT {

    @TempDir
    private static Path folder;

    @Autowired
    private ObjectProvider<StatePort> state;

    @DynamicPropertySource
    static void stateFile(DynamicPropertyRegistry registry) {
        registry.add("fabrica.state.file", () -> folder.resolve("fabrica.db").toString());
    }

    @Test
    void fileIsCreatedOnlyWhenTheStateIsUsed() {
        assertThat(Files.exists(folder.resolve("fabrica.db"))).isFalse();

        assertThat(state.getObject()).isInstanceOf(SqliteState.class);

        assertThat(Files.exists(folder.resolve("fabrica.db"))).isTrue();
    }
}
