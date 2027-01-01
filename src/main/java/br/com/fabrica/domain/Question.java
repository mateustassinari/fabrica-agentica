package br.com.fabrica.domain;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Uma dúvida do Planner sobre o pedido.
 *
 * @param suggestion o que vale se a pessoa não souber responder
 */
public record Question(String text, String suggestion) {

    private static final String QUESTION = "PERGUNTA:";
    private static final String SUGGESTION = "SUGESTÃO:";
    private static final String NONE = "SEM PERGUNTAS";

    public Question {
        if (text.isBlank() || suggestion.isBlank()) {
            throw new IllegalArgumentException("Toda pergunta precisa de texto e de sugestão");
        }
    }

    /**
     * Lê a resposta do Planner: linhas {@code PERGUNTA:} e {@code SUGESTÃO:}, aos pares, ou
     * {@code SEM PERGUNTAS}. Linhas fora desse formato são ignoradas, como uma frase de abertura.
     */
    public static Reading<List<Question>> read(String answer, int max) {
        List<Question> questions = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        String pending = null;
        boolean none = false;
        for (String line : answer.lines().map(String::strip).toList()) {
            if (line.startsWith(QUESTION)) {
                missingSuggestion(pending, problems);
                pending = line.substring(QUESTION.length()).strip();
            } else if (line.startsWith(SUGGESTION) && pending != null) {
                String suggestion = line.substring(SUGGESTION.length()).strip();
                if (pending.isEmpty() || suggestion.isEmpty()) {
                    problems.add("Pergunta ou sugestão vazia");
                } else {
                    questions.add(new Question(pending, suggestion));
                }
                pending = null;
            } else if (line.equals(NONE)) {
                none = true;
            }
        }
        missingSuggestion(pending, problems);
        if (questions.size() > max) {
            problems.add("São " + questions.size() + " perguntas, e o máximo é " + max);
        }
        if (questions.isEmpty() && problems.isEmpty() && !none) {
            problems.add("Nenhuma linha " + QUESTION + " nem " + NONE);
        }
        return new Reading<>(List.copyOf(questions), problems);
    }

    private static void missingSuggestion(@Nullable String pending, List<String> problems) {
        if (pending != null) {
            problems.add("Pergunta sem a linha " + SUGGESTION + " \"" + pending + "\"");
        }
    }
}
