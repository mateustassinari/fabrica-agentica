package br.com.fabrica.domain;

import java.time.Instant;

/** A aprovação de uma pessoa, presa ao conteúdo exato que ela leu (constituição, F8). */
public record Approval(Gate gate, ContentHash approvedHash, String approver, Instant at) {

    /** Vale só para o conteúdo aprovado: se ele mudou depois, é preciso aprovar de novo. */
    public boolean covers(ContentHash current) {
        return approvedHash.equals(current);
    }
}
