package br.com.fabrica.adapter.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.contract.StatePortContract;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O SQLite cumpre o contrato do estado e guarda os dados de um processo para o outro. */
class SqliteStateTest extends StatePortContract {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");

    @TempDir
    private Path folder;

    private Path file() {
        return folder.resolve("nova/fabrica.db");
    }

    @Override
    protected StatePort state() {
        return SqliteState.open(file());
    }

    @Test
    void createsTheFolderAndKeepsTheRunAfterReopening() {
        var created = Run.start(RunId.random(), "tarefa", T0);
        state().save(created);

        assertThat(Files.exists(file())).isTrue();
        assertThat(state().find(created.run().id())).contains(created.run());
        assertThat(state().events(created.run().id())).containsExactly(created.event());
    }

    /** Se o evento não puder ser gravado, a execução também não muda. */
    @Test
    void runDoesNotMoveWhenItsEventCannotBeSaved() throws SQLException {
        var state = state();
        var created = Run.start(RunId.random(), "tarefa", T0);
        state.save(created);
        execute("create trigger broken before insert on run_event begin select raise(abort, 'disco cheio'); end");

        assertThatThrownBy(() -> state.save(created.run().moveTo(RunState.PLANNING, "começou", T0)))
                .hasMessageContaining("disco cheio");

        assertThat(state.find(created.run().id())).contains(created.run());
    }

    @Test
    void historyCannotBeChangedOrErased() {
        state().save(Run.start(RunId.random(), "tarefa", T0));

        assertThatThrownBy(() -> execute("update run_event set reason = 'outra história'"))
                .hasMessageContaining("só aceita inclusão");
        assertThatThrownBy(() -> execute("delete from run_event")).hasMessageContaining("só aceita inclusão");
    }

    private void execute(String sql) throws SQLException {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file());
                var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
