package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.Attempt.Grade;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScoreTest {

    @Test
    void onlyEvaluatedAttemptsCount() {
        Score score = Score.of(List.of(attempt(1, Grade.SUCCESS, 100, "0.10", 60), Attempt.interrupted(2),
                attempt(3, Grade.FAILURE, 900, "0.90", 200), attempt(4, Grade.SUCCESS, 300, "0.20", 80)));

        assertThat(score).isEqualTo(new Score(2, 3, 1, 300, new BigDecimal("0.20"), Duration.ofSeconds(80)));
    }

    @Test
    void evenQuantityUsesTheAverageOfTheTwoInTheMiddle() {
        Score score = Score.of(List.of(attempt(1, Grade.SUCCESS, 100, "0.10", 60),
                attempt(2, Grade.SUCCESS, 200, "0.30", 80)));

        assertThat(score.medianTokens()).isEqualTo(150);
        assertThat(score.medianCostUsd()).isEqualByComparingTo("0.20");
        assertThat(score.medianTook()).isEqualTo(Duration.ofSeconds(70));
    }

    /** O agente parado pelo tempo não informa o gasto: um zero baixaria a mediana sem ser verdade. */
    @Test
    void unknownSpendingStaysOutOfTheMedian() {
        Score score = Score.of(List.of(attempt(1, Grade.FAILURE, 0, "0", 3_600), attempt(2, Grade.SUCCESS, 500, "0.50", 60)));

        assertThat(score.medianTokens()).isEqualTo(500);
        assertThat(score.counted()).isEqualTo(2);
    }

    @Test
    void emptyRoundHasNoNumbers() {
        assertThat(Score.of(List.of()).counted()).isZero();
    }

    private static Attempt attempt(int number, Grade grade, long tokens, String cost, int seconds) {
        return new Attempt(number, grade, "id", 0, tokens, new BigDecimal(cost), Duration.ofSeconds(seconds), 0, List.of());
    }
}
