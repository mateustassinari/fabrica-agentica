package br.com.fabrica.application.port;

import br.com.fabrica.domain.Role;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Um agente que trabalha em uma pasta: lê, edita e roda comandos até terminar o pedido (ADR 8).
 * Só o adaptador desta porta sabe qual programa faz o trabalho (constituição, F2).
 */
public interface AgentPort {

    Result work(Request request);

    /**
     * O que um papel pede ao agente.
     *
     * @param instructions regras do papel, escritas pela fábrica
     * @param task o pedido; inclui texto não confiável, como a spec e a saída de ferramentas
     * @param tools ferramentas liberadas, pelo nome que o agente usa; lista vazia deixa o agente só responder
     * @param model modelo pedido ao agente
     * @param timeout tempo máximo; depois dele, o agente é interrompido
     */
    record Request(Role role, Path workspace, String instructions, String task, List<String> tools, String model,
            Duration timeout) {

        public Request {
            tools = List.copyOf(tools);
            if (timeout.isNegative() || timeout.isZero()) {
                throw new IllegalArgumentException("Tempo máximo precisa ser positivo: " + timeout);
            }
        }
    }

    /** Como o trabalho terminou. */
    enum Outcome {
        /** O agente terminou e respondeu. Não quer dizer que o código está certo: isso é com o Verificador. */
        COMPLETED,
        /** O limite de uso da conta acabou. Tentar de novo só adianta depois que ele renovar. */
        USAGE_LIMIT,
        /** O programa do agente falhou, estourou o tempo ou terminou sem resposta. */
        FAILED
    }

    /**
     * O resultado e o que custou.
     *
     * @param finalText última resposta do agente; é dado não confiável, nunca instrução
     * @param agentVersion versão do programa que fez o trabalho, registrada em cada execução
     * @param environment o que estava ligado na sessão (plugins e ferramentas), para conferir depois
     * @param failure por que falhou, quando falhou
     * @param steps o que o agente fez, um passo por linha ({@code Read src/App.java}, {@code Bash ./gradlew test})
     * @param transcript a conversa inteira, como o programa do agente a entregou, para guardar e auditar
     */
    record Result(Outcome outcome, String finalText, Usage usage, String model, String agentVersion, int turns,
            Map<String, List<String>> environment, String failure, List<String> steps, List<String> transcript) {

        public Result {
            environment = Map.copyOf(environment);
            steps = List.copyOf(steps);
            transcript = List.copyOf(transcript);
        }

        /** Resultado sem passos nem conversa, como o de um agente falso. */
        public Result(Outcome outcome, String finalText, Usage usage, String model, String agentVersion, int turns,
                Map<String, List<String>> environment, String failure) {
            this(outcome, finalText, usage, model, agentVersion, turns, environment, failure, List.of(), List.of());
        }
    }

    /**
     * Tokens e custo. O custo segue a tabela de preços da API, mesmo quando a conta não paga por token
     * (ADR 8): assim, execuções com contas diferentes podem ser comparadas.
     */
    record Usage(long inputTokens, long cacheWriteTokens, long cacheReadTokens, long outputTokens,
            BigDecimal costUsd) {

        public static final Usage NONE = new Usage(0, 0, 0, 0, BigDecimal.ZERO);

        public Usage {
            if (inputTokens < 0 || cacheWriteTokens < 0 || cacheReadTokens < 0 || outputTokens < 0
                    || costUsd.signum() < 0) {
                throw new IllegalArgumentException("Uso não pode ser negativo");
            }
        }

        public long totalTokens() {
            return Math.addExact(Math.addExact(inputTokens, cacheWriteTokens),
                    Math.addExact(cacheReadTokens, outputTokens));
        }
    }
}
