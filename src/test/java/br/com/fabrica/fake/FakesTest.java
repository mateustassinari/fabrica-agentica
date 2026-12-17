package br.com.fabrica.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import br.com.fabrica.application.port.ModelPort;
import br.com.fabrica.application.port.SandboxPort.ExecResult;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.Role;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Os fakes fazem o que prometem, sozinhos e juntos. */
class FakesTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-10T12:00:00Z"), ZoneOffset.UTC);
    private static final List<String> TEST = List.of("./gradlew", "test");

    @TempDir
    private Path temp;

    /** Uma volta curta pelas seis portas: prova que elas bastam para conduzir uma tarefa. */
    @Test
    void sixPortsCarryATaskFromCheckoutToDiff() {
        var app = new WorkspacePath("src/App.java");
        var repo = new FakeRepo(temp).revision("alvo", "v1", Map.of("src/App.java", "class App {}"));
        var model = new FakeModel().reply(Role.PLANNER, "a spec").reply(Role.BUILDER, "class App { int x; }");
        var sandbox = new FakeSandbox()
                .result(TEST, new ExecResult(1, "1 teste falhou", false))
                .result(TEST, new ExecResult(0, "ok", false));
        var approval = FakeApproval.automatic(CLOCK);
        var state = new InMemoryState();
        var telemetry = new InMemoryTelemetry();

        var created = Run.start(RunId.random(), "tarefa", CLOCK.instant());
        state.save(created);
        var id = created.run().id();
        Path workspace = repo.checkout("alvo", "v1");

        try (var run = telemetry.start("run", Map.of()); var session = sandbox.open(workspace)) {
            String spec = model.call(request(Role.PLANNER)).text();
            approval.request(id, Gate.SPEC, ContentHash.of(spec));
            assertThat(approval.find(id, Gate.SPEC)).get()
                    .satisfies(a -> assertThat(a.covers(ContentHash.of(spec))).isTrue());

            try (var iteration = telemetry.start("iteration", Map.of("number", "1"))) {
                assertThat(session.exec(TEST, Duration.ofMinutes(1)).succeeded()).isFalse();
                iteration.fail("testes vermelhos");
            }
            session.writeFile(app, model.call(request(Role.BUILDER)).text());
            assertThat(session.exec(TEST, Duration.ofMinutes(1)).succeeded()).isTrue();
        }
        state.save(created.run().moveTo(RunState.PLANNING, "começou", CLOCK.instant()));

        assertThat(repo.diff(workspace).changedFiles()).containsExactly(app);
        assertThat(state.find(id)).get().extracting(Run::state).isEqualTo(RunState.PLANNING);
        assertThat(telemetry.finished()).extracting("name", "parent", "failure").containsExactly(
                tuple("iteration", "run", "testes vermelhos"),
                tuple("run", null, null));
    }

    @Test
    void modelAnswersEachRoleInOrderAndFailsWhenExhausted() {
        var model = new FakeModel().reply(Role.FIXER, "primeira").reply(Role.FIXER, "segunda");

        assertThat(model.call(request(Role.FIXER)).text()).isEqualTo("primeira");
        assertThat(model.call(request(Role.FIXER)).text()).isEqualTo("segunda");
        assertThatThrownBy(() -> model.call(request(Role.FIXER))).hasMessageContaining("FIXER");
        assertThat(model.requests()).hasSize(3);
    }

    @Test
    void manualApprovalWaitsForThePerson() {
        var approval = FakeApproval.manual(CLOCK);
        var id = RunId.random();
        var spec = ContentHash.of("spec");

        approval.request(id, Gate.SPEC, spec);
        assertThat(approval.find(id, Gate.SPEC)).isEmpty();

        approval.approve(id, Gate.SPEC, spec);
        assertThat(approval.find(id, Gate.SPEC)).isPresent();
        assertThat(approval.find(id, Gate.PLAN)).isEmpty();
    }

    @Test
    void timedOutCommandNeverSucceeds() {
        assertThat(new ExecResult(0, "", true).succeeded()).isFalse();
    }

    @Test
    void sandboxRefusesUnscriptedCommandsAndUseAfterClose() throws IOException {
        var session = new FakeSandbox().open(Files.createDirectory(temp.resolve("w")));

        assertThatThrownBy(() -> session.exec(TEST, Duration.ofSeconds(1))).hasMessageContaining("gradlew");
        assertThat(session.readFile(new WorkspacePath("nada.txt"))).isEmpty();
        session.close();
        assertThatThrownBy(() -> session.readFile(new WorkspacePath("a"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void diffSeesCreatedChangedAndDeletedFiles() throws IOException {
        var repo = new FakeRepo(temp).revision("alvo", "v1", Map.of("a.txt", "1", "b.txt", "2", "c.txt", "3"));
        Path workspace = repo.checkout("alvo", "v1");
        assertThat(repo.diff(workspace).isEmpty()).isTrue();

        Files.writeString(workspace.resolve("a.txt"), "mudou");
        Files.delete(workspace.resolve("b.txt"));
        Files.writeString(workspace.resolve("novo.txt"), "4");

        assertThat(repo.diff(workspace).changedFiles())
                .extracting(WorkspacePath::value).containsExactly("a.txt", "b.txt", "novo.txt");
        assertThat(repo.diff(repo.checkout("alvo", "v1")).isEmpty()).isTrue();
    }

    private static ModelPort.Request request(Role role) {
        return new ModelPort.Request(role, "regras", "entrada", 1_000);
    }
}
