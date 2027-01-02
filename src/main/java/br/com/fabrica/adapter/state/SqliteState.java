package br.com.fabrica.adapter.state;

import br.com.fabrica.application.port.SpecRequests;
import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.Progress;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunEvent;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.domain.Spent;
import br.com.fabrica.domain.Transition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteConfig.JournalMode;
import org.sqlite.SQLiteConfig.SynchronousMode;
import org.sqlite.SQLiteDataSource;

/**
 * O estado das execuções num arquivo SQLite (ADR 7). A execução e o evento são gravados na mesma
 * transação: se o processo cair no meio, vale o que estava antes.
 */
public final class SqliteState implements StatePort {

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    private SqliteState(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
        this.transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
    }

    /** Abre o arquivo e atualiza as tabelas. Na primeira vez, cria a pasta e o arquivo. */
    public static SqliteState open(Path file) {
        Path absolute = file.toAbsolutePath();
        try {
            Files.createDirectories(absolute.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível criar a pasta de " + absolute, e);
        }
        var dataSource = dataSource(absolute);
        Flyway.configure().dataSource(dataSource).load().migrate();
        return new SqliteState(dataSource);
    }

    /** Os pedidos de spec, guardados no mesmo arquivo. */
    public SpecRequests specRequests() {
        return new SqliteSpecRequests(jdbc, transaction);
    }

    private static DataSource dataSource(Path file) {
        var config = new SQLiteConfig();
        // Quem lê não espera quem grava: dá para consultar uma execução enquanto outra anda.
        config.setJournalMode(JournalMode.WAL);
        // Cada transação só termina depois de chegar ao disco.
        config.setSynchronous(SynchronousMode.FULL);
        // No SQLite, a chave estrangeira só vale se for ligada em cada conexão.
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5_000);
        var dataSource = new SQLiteDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + file);
        return dataSource;
    }

    @Override
    public void save(Transition transition) {
        transaction.executeWithoutResult(status -> {
            Run run = transition.run();
            RunEvent event = transition.event();
            int changed = event.from() == null ? insert(run) : update(run, event.from());
            if (changed == 0) {
                throw new IllegalStateException("A transição não parte do estado gravado da execução " + run.id());
            }
            appendErrors(run);
            append(event);
        });
    }

    /** Não faz nada se a execução já existe; quem chama recusa. */
    private int insert(Run run) {
        return bind(jdbc.sql("""
                insert into run (id, task, state, spec_hash, plan_hash,
                                 spec_approval_hash, spec_approval_by, spec_approval_at,
                                 plan_approval_hash, plan_approval_by, plan_approval_at,
                                 artifact_hash, verified_hash, fixes, spent_tokens, spent_time_nanos)
                values (:id, :task, :state, :spec, :plan, :specApproval, :specBy, :specAt,
                        :planApproval, :planBy, :planAt, :artifact, :verified, :fixes, :tokens, :nanos)
                on conflict (id) do nothing
                """), run).param("task", run.task()).update();
    }

    /** Só altera se a execução ainda estiver no estado de onde a transição parte. */
    private int update(Run run, RunState from) {
        return bind(jdbc.sql("""
                update run
                set state = :state, spec_hash = :spec, plan_hash = :plan,
                    spec_approval_hash = :specApproval, spec_approval_by = :specBy, spec_approval_at = :specAt,
                    plan_approval_hash = :planApproval, plan_approval_by = :planBy, plan_approval_at = :planAt,
                    artifact_hash = :artifact, verified_hash = :verified,
                    fixes = :fixes, spent_tokens = :tokens, spent_time_nanos = :nanos
                where id = :id and state = :from
                """), run).param("from", from.name()).update();
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec sql, Run run) {
        Progress progress = run.progress();
        Approval spec = progress.specApproval();
        Approval plan = progress.planApproval();
        return sql.param("id", run.id().toString())
                .param("state", run.state().name())
                .param("spec", hex(progress.spec()))
                .param("plan", hex(progress.plan()))
                .param("specApproval", spec == null ? null : spec.approvedHash().hex())
                .param("specBy", spec == null ? null : spec.approver())
                .param("specAt", spec == null ? null : spec.at().toString())
                .param("planApproval", plan == null ? null : plan.approvedHash().hex())
                .param("planBy", plan == null ? null : plan.approver())
                .param("planAt", plan == null ? null : plan.at().toString())
                .param("artifact", hex(progress.artifact()))
                .param("verified", hex(progress.verified()))
                .param("fixes", progress.fixes())
                .param("tokens", progress.spent().tokens())
                .param("nanos", progress.spent().time().toNanos());
    }

    /** A lista de erros só cresce: grava os que ainda não estão lá. */
    private void appendErrors(Run run) {
        List<ContentHash> errors = run.progress().errors();
        int saved = jdbc.sql("select count(*) from run_error where run_id = :id")
                .param("id", run.id().toString()).query(Integer.class).single();
        for (int position = saved; position < errors.size(); position++) {
            jdbc.sql("insert into run_error (run_id, position, error_hash) values (:id, :position, :error)")
                    .param("id", run.id().toString())
                    .param("position", position)
                    .param("error", errors.get(position).hex())
                    .update();
        }
    }

    private void append(RunEvent event) {
        RunState from = event.from();
        jdbc.sql("""
                insert into run_event (run_id, position, from_state, to_state, reason, at)
                values (:id, (select count(*) from run_event where run_id = :id), :from, :to, :reason, :at)
                """)
                .param("id", event.runId().toString())
                .param("from", from == null ? null : from.name())
                .param("to", event.to().name())
                .param("reason", event.reason())
                .param("at", event.at().toString())
                .update();
    }

    @Override
    public Optional<Run> find(RunId id) {
        // As duas leituras na mesma transação: sem isso, outro comando poderia gravar entre elas.
        return transaction.execute(status -> {
            List<ContentHash> errors = jdbc
                    .sql("select error_hash from run_error where run_id = :id order by position")
                    .param("id", id.toString())
                    .query((row, number) -> new ContentHash(row.getString("error_hash"))).list();
            return jdbc.sql("select * from run where id = :id")
                    .param("id", id.toString())
                    .query((row, number) -> run(id, row, errors)).optional();
        });
    }

    @Override
    public List<Run> all() {
        // rowid segue a ordem em que as execuções foram criadas.
        return jdbc.sql("select id from run order by rowid desc").query(String.class).list().stream()
                .flatMap(id -> find(new RunId(UUID.fromString(id))).stream()).toList();
    }

    @Override
    public List<RunEvent> events(RunId id) {
        return jdbc.sql("select * from run_event where run_id = :id order by position")
                .param("id", id.toString())
                .query((row, number) -> event(id, row)).list();
    }

    private static Run run(RunId id, ResultSet row, List<ContentHash> errors) throws SQLException {
        var progress = new Progress(
                hash(row.getString("spec_hash")),
                hash(row.getString("plan_hash")),
                approval(Gate.SPEC, row, "spec_approval"),
                approval(Gate.PLAN, row, "plan_approval"),
                hash(row.getString("artifact_hash")),
                hash(row.getString("verified_hash")),
                row.getInt("fixes"),
                errors,
                new Spent(row.getLong("spent_tokens"), Duration.ofNanos(row.getLong("spent_time_nanos"))));
        return new Run(id, row.getString("task"), RunState.valueOf(row.getString("state")), progress);
    }

    private static RunEvent event(RunId id, ResultSet row) throws SQLException {
        String from = row.getString("from_state");
        return new RunEvent(id, from == null ? null : RunState.valueOf(from),
                RunState.valueOf(row.getString("to_state")), row.getString("reason"),
                Instant.parse(row.getString("at")));
    }

    private static @Nullable Approval approval(Gate gate, ResultSet row, String prefix) throws SQLException {
        ContentHash approved = hash(row.getString(prefix + "_hash"));
        return approved == null ? null : new Approval(gate, approved, row.getString(prefix + "_by"),
                Instant.parse(row.getString(prefix + "_at")));
    }

    private static @Nullable ContentHash hash(@Nullable String hex) {
        return hex == null ? null : new ContentHash(hex);
    }

    private static @Nullable String hex(@Nullable ContentHash hash) {
        return hash == null ? null : hash.hex();
    }
}
