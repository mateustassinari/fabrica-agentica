package br.com.fabrica.adapter.state;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.SpecRequests;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.WorkspacePath;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** O conteúdo de cada pedido de spec, no mesmo arquivo do estado (ADR 15). */
final class SqliteSpecRequests implements SpecRequests {

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    SqliteSpecRequests(JdbcClient jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    @Override
    public void create(RunId id, Order order) {
        WorkspacePath directory = order.source().directory();
        jdbc.sql("""
                insert into spec_request (run_id, repository, revision, directory, model, stage_timeout_nanos, max_tokens)
                values (:id, :repository, :revision, :directory, :model, :timeout, :tokens)
                """)
                .param("id", id.toString())
                .param("repository", order.source().repository())
                .param("revision", order.source().revision())
                .param("directory", directory == null ? null : directory.value())
                .param("model", order.model())
                .param("timeout", order.stageTimeout().toNanos())
                .param("tokens", order.maxTokens())
                .update();
    }

    @Override
    public Optional<Order> find(RunId id) {
        return jdbc.sql("select * from spec_request where run_id = :id").param("id", id.toString())
                .query((row, number) -> {
                    String directory = row.getString("directory");
                    var source = new RepoPort.Source(row.getString("repository"), row.getString("revision"),
                            directory == null ? null : new WorkspacePath(directory));
                    return new Order(source, row.getString("model"),
                            Duration.ofNanos(row.getLong("stage_timeout_nanos")), row.getLong("max_tokens"));
                }).optional();
    }

    @Override
    public void saveQuestions(RunId id, int round, List<Question> questions) {
        transaction.executeWithoutResult(status -> {
            jdbc.sql("delete from spec_question where run_id = :id and round >= :round")
                    .param("id", id.toString()).param("round", round).update();
            int position = jdbc.sql("select count(*) from spec_question where run_id = :id")
                    .param("id", id.toString()).query(Integer.class).single();
            for (Question question : questions) {
                position++;
                jdbc.sql("""
                        insert into spec_question (run_id, position, round, text, suggestion)
                        values (:id, :position, :round, :text, :suggestion)
                        """)
                        .param("id", id.toString())
                        .param("position", position)
                        .param("round", round)
                        .param("text", question.text())
                        .param("suggestion", question.suggestion())
                        .update();
            }
        });
    }

    @Override
    public void saveAnswer(RunId id, int number, Answer answer) {
        int changed = jdbc.sql("""
                update spec_question set answer = :answer
                where run_id = :id and position = :position and text = :question
                """)
                .param("answer", answer.text())
                .param("id", id.toString())
                .param("position", number)
                .param("question", answer.question().text())
                .update();
        if (changed == 0) {
            throw new IllegalArgumentException("A pergunta " + number + " não é desta execução");
        }
    }

    @Override
    public List<Item> interview(RunId id) {
        return jdbc.sql("select * from spec_question where run_id = :id order by position").param("id", id.toString())
                .query((row, number) -> {
                    var question = new Question(row.getString("text"), row.getString("suggestion"));
                    String answer = row.getString("answer");
                    return new Item(row.getInt("round"), question, answer == null ? null : new Answer(question, answer));
                }).list();
    }

    @Override
    public void saveCorrection(RunId id, String comment) {
        jdbc.sql("""
                insert into spec_correction (run_id, position, comment)
                values (:id, (select count(*) + 1 from spec_correction where run_id = :id), :comment)
                """)
                .param("id", id.toString()).param("comment", comment).update();
    }

    @Override
    public Optional<String> lastCorrection(RunId id) {
        return jdbc.sql("select comment from spec_correction where run_id = :id order by position desc limit 1")
                .param("id", id.toString()).query(String.class).optional();
    }
}
