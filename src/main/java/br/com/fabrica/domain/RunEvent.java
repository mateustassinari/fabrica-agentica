package br.com.fabrica.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Registro de uma mudança de estado, usado para auditar e para retomar a execução.
 *
 * @param from estado anterior; nulo só no evento que cria a execução
 */
public record RunEvent(RunId runId, @Nullable RunState from, RunState to, String reason, Instant at) {
}
