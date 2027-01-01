package br.com.fabrica.domain;

import java.util.Locale;
import java.util.Set;

/**
 * A resposta de uma pessoa a uma pergunta do Planner.
 *
 * @param text vazio quando ela não soube responder: vale a sugestão, marcada como suposição na spec
 */
public record Answer(Question question, String text) {

    private static final Set<String> UNKNOWN = Set.of("", "não sei", "nao sei");

    public Answer {
        String typed = text.strip();
        text = UNKNOWN.contains(typed.toLowerCase(Locale.ROOT)) ? "" : typed;
    }

    public boolean known() {
        return !text.isEmpty();
    }
}
