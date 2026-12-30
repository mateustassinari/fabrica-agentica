package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.Attempt;
import br.com.fabrica.application.Attempt.Grade;
import br.com.fabrica.application.port.RoundArchive;
import br.com.fabrica.application.port.RoundArchive.Saved;
import br.com.fabrica.application.port.RoundArchive.Settings;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import picocli.CommandLine;

class ScoreboardTest {

    private final StringWriter output = new StringWriter();

    @Test
    void everyRoundIsARowSortedByTask() {
        execute(List.of(
                new Saved(new Settings("id-d3", "D3", "modelo", "c", 7), List.of(attempt(1, Grade.FAILURE, 2))),
                new Saved(new Settings("id-d1", "D1", "modelo", "c", 12), List.of(attempt(1, Grade.SUCCESS, 12),
                        Attempt.interrupted(2), attempt(3, Grade.FAILURE, 11)))));

        assertThat(output.toString().lines().skip(2).limit(2)).containsExactly(
                "| D1 | modelo | 1 de 2 | 12/12, 11/12 | 1000 | US$ 0.13 | 60 s | 1 | id-d1 |",
                "| D3 | modelo | 0 de 1 | 2/7 | 1000 | US$ 0.13 | 60 s | 0 | id-d3 |");
    }

    @Test
    void withoutRoundsThereIsNoTable() {
        execute(List.of());

        assertThat(output.toString()).contains("Nenhuma rodada").doesNotContain("|");
    }

    private void execute(List<Saved> rounds) {
        RoundArchive archive = new RoundArchive() {
            @Override
            public Journal open(Settings settings) {
                throw new AssertionError("O placar não abre rodada");
            }

            @Override
            public List<Saved> list() {
                return rounds;
            }
        };
        var beans = new StaticListableBeanFactory(Map.of("rounds", archive));
        new CommandLine(new ScoreCommand(beans.getBeanProvider(RoundArchive.class))).setOut(new PrintWriter(output))
                .execute();
    }

    private static Attempt attempt(int number, Grade grade, int passed) {
        return new Attempt(number, grade, "registro", passed, 1_000, new BigDecimal("0.13"), Duration.ofSeconds(60), 0,
                List.of());
    }
}
