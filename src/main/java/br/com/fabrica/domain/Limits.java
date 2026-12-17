package br.com.fabrica.domain;

import java.time.Duration;

/**
 * Até onde uma execução pode ir.
 *
 * @param maxFixes correções permitidas; a primeira versão do código não conta
 * @param maxTokens tokens de entrada e saída somados, em todos os papéis
 * @param maxTime tempo de trabalho, sem contar a espera por aprovação
 */
public record Limits(int maxFixes, long maxTokens, Duration maxTime) {

    public Limits {
        if (maxFixes < 0 || maxTokens <= 0 || !maxTime.isPositive()) {
            throw new IllegalArgumentException(
                    "Limites inválidos: " + maxFixes + " correções, " + maxTokens + " tokens, " + maxTime);
        }
    }
}
