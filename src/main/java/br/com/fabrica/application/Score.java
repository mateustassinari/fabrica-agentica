package br.com.fabrica.application;

import br.com.fabrica.application.Attempt.Grade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;

/**
 * O resumo de uma rodada. Só entram as tentativas avaliadas.
 *
 * @param redone quantas não puderam ser avaliadas
 * @param medianTokens mediana dos tokens; uma tentativa interrompida pelo tempo não informa o gasto e fica
 *     de fora desta conta e da de custo
 */
public record Score(int successes, int counted, int redone, long medianTokens, BigDecimal medianCostUsd,
        Duration medianTook) {

    public static Score of(List<Attempt> attempts) {
        List<Attempt> counted = attempts.stream().filter(Attempt::counts).toList();
        List<Attempt> measured = counted.stream().filter(attempt -> attempt.tokens() > 0).toList();
        return new Score(
                (int) counted.stream().filter(attempt -> attempt.grade() == Grade.SUCCESS).count(),
                counted.size(),
                attempts.size() - counted.size(),
                median(measured.stream().map(attempt -> BigDecimal.valueOf(attempt.tokens())).toList()).longValue(),
                median(measured.stream().map(Attempt::costUsd).toList()),
                Duration.ofMillis(median(counted.stream()
                        .map(attempt -> BigDecimal.valueOf(attempt.took().toMillis())).toList()).longValue()));
    }

    /** O valor do meio. Com quantidade par, a média dos dois do meio. */
    private static BigDecimal median(List<BigDecimal> values) {
        if (values.isEmpty()) {
            return BigDecimal.ZERO;
        }
        List<BigDecimal> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1
                ? sorted.get(middle)
                : sorted.get(middle - 1).add(sorted.get(middle)).divide(BigDecimal.TWO, 6, RoundingMode.HALF_UP);
    }
}
