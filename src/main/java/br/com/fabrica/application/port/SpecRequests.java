package br.com.fabrica.application.port;

import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.RunId;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * O que a escrita de uma spec precisa para continuar depois de uma parada (ADR 15). O estado da execução
 * fica em {@link StatePort}; aqui fica o conteúdo.
 */
public interface SpecRequests {

    /**
     * De onde o projeto é copiado e até onde o Planner pode ir.
     *
     * @param source com o commit exato: uma branch pode andar entre uma parada e outra
     * @param stageTimeout tempo máximo de cada passo do agente
     * @param maxTokens soma de todos os passos
     */
    record Order(RepoPort.Source source, String model, Duration stageTimeout, long maxTokens) {

        public Order {
            if (maxTokens <= 0 || !stageTimeout.isPositive()) {
                throw new IllegalArgumentException("Limites inválidos: " + maxTokens + " tokens, " + stageTimeout);
            }
        }
    }

    /**
     * Uma pergunta e o que a pessoa respondeu.
     *
     * @param answer {@code null} enquanto ela não respondeu; "não sei" também é uma resposta
     */
    record Item(Question question, @Nullable Answer answer) {
    }

    void create(RunId id, Order order);

    Optional<Order> find(RunId id);

    /** Troca as perguntas guardadas: se o passo for refeito, valem as novas. */
    void saveQuestions(RunId id, List<Question> questions);

    /**
     * Guarda uma resposta assim que ela é dada.
     *
     * @param number a partir de 1
     */
    void saveAnswer(RunId id, int number, Answer answer);

    List<Item> interview(RunId id);

    /** O que a pessoa pediu para mudar ao recusar a spec. */
    void saveCorrection(RunId id, String comment);

    Optional<String> lastCorrection(RunId id);
}
