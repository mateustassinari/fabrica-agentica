package br.com.fabrica.adapter.state;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunEvent;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** O estado sobrevive ao que acontece de verdade: o processo morre no meio, ou dois comandos competem. */
@Timeout(120)
class SqliteStateCrashIT {

    private static final Instant T0 = Instant.parse("2027-01-10T12:00:00Z");
    private static final int KILLS = 5;
    private static final List<RunState> WORKING =
            List.of(RunState.NEW, RunState.ASKING, RunState.SPECIFYING, RunState.PLANNING);

    @TempDir
    private Path folder;

    /** Mata o processo com kill -9 várias vezes; a cada volta, a execução continua de onde estava. */
    @Test
    void runContinuesFromTheLastSavedStepAfterBeingKilled() throws Exception {
        Path file = folder.resolve("fabrica.db");
        var id = RunId.random();
        int before = 0;

        for (int kill = 0; kill < KILLS; kill++) {
            int confirmed = runAndKill(file, id, 20 + 7 * kill);

            var state = SqliteState.open(file);
            Run run = state.find(id).orElseThrow();
            List<RunEvent> events = state.events(id);
            // Nada do que foi confirmado se perdeu, e a execução e o histórico contam a mesma coisa.
            assertThat(events.size()).isGreaterThanOrEqualTo(before + confirmed);
            assertThat(run.state()).isEqualTo(events.getLast().to());
            for (int i = 1; i < events.size(); i++) {
                assertThat(events.get(i).from()).isEqualTo(events.get(i - 1).to());
            }
            // O gasto só cresce nos passos de trabalho: criar, aprovar e recusar não gastam.
            long working = events.stream().filter(event -> event.from() != null
                    && WORKING.contains(event.from())).count();
            assertThat(run.progress().spent().tokens()).isEqualTo(working);
            before = events.size();
        }
    }

    /** @return quantos passos o processo confirmou antes de morrer */
    private static int runAndKill(Path file, RunId id, int steps) throws IOException, InterruptedException {
        var process = new ProcessBuilder(EndlessRun.command(file, id))
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        int confirmed = 0;
        try (var output = process.inputReader()) {
            while (confirmed < steps) {
                String line = output.readLine();
                assertThat(line).as("o processo parou sozinho").isNotNull();
                if (line.startsWith(EndlessRun.SAVED)) {
                    confirmed = Integer.parseInt(line.substring(EndlessRun.SAVED.length()));
                }
            }
        } finally {
            process.destroyForcibly().waitFor();
        }
        return confirmed;
    }

    /** Dois comandos avançam a mesma execução ao mesmo tempo: um grava, o outro é recusado. */
    @RepeatedTest(20)
    void onlyOneOfTwoCompetingCommandsAdvancesTheRun() throws Exception {
        Path file = folder.resolve("fabrica.db");
        var created = Run.start(RunId.random(), "tarefa", T0);
        SqliteState.open(file).save(created);
        var start = new CyclicBarrier(2);

        Callable<Boolean> advance = () -> {
            var state = SqliteState.open(file);
            var run = state.find(created.run().id()).orElseThrow();
            // Com limite: se o outro comando falhar antes da largada, este não espera para sempre.
            start.await(30, TimeUnit.SECONDS);
            try {
                state.save(run.moveTo(RunState.ASKING, "começou", T0));
                return true;
            } catch (IllegalStateException refused) {
                return false;
            }
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(advance);
            var second = threads.submit(advance);
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(SqliteState.open(file).events(created.run().id())).hasSize(2);
    }
}
