package br.com.fabrica.domain;

import java.time.Duration;

/** Quanto um passo gastou. O tempo à espera de uma pessoa não entra. */
public record Spent(long tokens, Duration time) {

    public static final Spent NOTHING = new Spent(0, Duration.ZERO);

    public Spent {
        if (tokens < 0 || time.isNegative()) {
            throw new IllegalArgumentException("Gasto não pode ser negativo: " + tokens + " tokens, " + time);
        }
    }

    public Spent plus(Spent other) {
        return new Spent(Math.addExact(tokens, other.tokens), time.plus(other.time));
    }
}
