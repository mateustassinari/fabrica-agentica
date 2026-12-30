package br.com.fabrica.cli;

import br.com.fabrica.application.Attempt;
import br.com.fabrica.application.Score;
import br.com.fabrica.application.port.RoundArchive;
import java.io.PrintWriter;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/** O placar em Markdown: uma linha por rodada. */
final class Scoreboard {

    private Scoreboard() {
    }

    static void print(PrintWriter out, List<RoundArchive.Saved> rounds) {
        out.printf("| Tarefa | Modelo | Acertos | Testes escondidos | Tokens | Custo | Tempo | Refeitas | Rodada |%n");
        out.printf("| --- | --- | --- | --- | --- | --- | --- | --- | --- |%n");
        rounds.stream().sorted(Comparator.comparing((RoundArchive.Saved round) -> round.settings().task())
                .thenComparing(round -> round.settings().model())
                .thenComparing(round -> round.settings().id())).forEach(round -> row(out, round));
        out.printf("%nTokens, custo e tempo são a mediana das tentativas avaliadas. O custo segue a tabela de preços "
                + "da API.%n");
        out.flush();
    }

    private static void row(PrintWriter out, RoundArchive.Saved round) {
        Score score = Score.of(round.attempts());
        int cases = round.settings().hiddenCases();
        List<String> hidden = round.attempts().stream().filter(Attempt::counts)
                .map(attempt -> attempt.hiddenPassed() + "/" + cases).toList();
        out.printf("| %s | %s | %d de %d | %s | %d | US$ %s | %d s | %d | %s |%n", round.settings().task(),
                round.settings().model(), score.successes(), score.counted(), String.join(", ", hidden),
                score.medianTokens(), score.medianCostUsd().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                score.medianTook().toSeconds(), score.redone(), round.settings().id());
    }

    static void print(PrintWriter out, Attempt attempt, int cases) {
        out.printf("Tentativa %d: %s, %d de %d testes escondidos, %d tokens, %d s%n", attempt.number(),
                switch (attempt.grade()) {
                    case SUCCESS -> "ACERTOU";
                    case FAILURE -> "ERROU";
                    case NOT_EVALUATED -> "NÃO AVALIADA";
                }, attempt.hiddenPassed(), cases, attempt.tokens(), attempt.took().toSeconds());
        attempt.reasons().forEach(reason -> out.printf("  %s%n", reason));
        out.printf("  Registro: %s%n", attempt.trial());
        out.flush();
    }
}
