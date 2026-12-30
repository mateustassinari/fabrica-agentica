package br.com.fabrica.application.port;

import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.Role;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Um agente que trabalha em uma pasta: lê, edita e roda comandos até terminar o pedido (ADR 8).
 * Só o adaptador desta porta sabe qual programa faz o trabalho (constituição, F2).
 */
public interface AgentPort {

    Result work(Request request);

    /**
     * O que, na configuração do próprio agente, pode mudar o resultado: a versão do programa e as
     * verificações que ele roda. Duas execuções só se comparam com o mesmo valor.
     */
    default String setup() {
        return "";
    }

    /**
     * O que um papel pede ao agente.
     *
     * @param instructions regras do papel, escritas pela fábrica
     * @param task o pedido; inclui texto não confiável, como a spec e a saída de ferramentas
     * @param tools ferramentas liberadas, pelo nome que o agente usa; lista vazia deixa o agente só responder
     * @param model modelo pedido ao agente
     * @param timeout tempo máximo; depois dele, o agente é interrompido
     * @param protectedPaths caminhos que o agente não consegue alterar (constituição, F7)
     * @param checks verificações que rodam sozinhas enquanto ele trabalha; {@code null} para nenhuma
     */
    record Request(Role role, Path workspace, String instructions, String task, List<String> tools, String model,
            Duration timeout, ProtectedPaths protectedPaths, @Nullable Checks checks) {

        public Request {
            tools = List.copyOf(tools);
            if (timeout.isNegative() || timeout.isZero()) {
                throw new IllegalArgumentException("Tempo máximo precisa ser positivo: " + timeout);
            }
        }

        /** Pedido sem caminhos protegidos nem verificações. */
        public Request(Role role, Path workspace, String instructions, String task, List<String> tools, String model,
                Duration timeout) {
            this(role, workspace, instructions, task, tools, model, timeout, ProtectedPaths.of(List.of()), null);
        }
    }

    /**
     * Verificações que rodam sem o agente pedir. Quando uma falha, ele recebe o erro e continua.
     *
     * @param afterEdit comando que roda depois de cada arquivo Java alterado
     * @param beforeFinish comando que roda quando o agente tenta terminar
     * @param maxReturns quantas vezes a verificação do fim manda o agente de volta; depois, ele termina assim mesmo
     * @param timeout tempo máximo de cada verificação
     */
    record Checks(List<String> afterEdit, List<String> beforeFinish, int maxReturns, Duration timeout) {

        public Checks {
            afterEdit = List.copyOf(afterEdit);
            beforeFinish = List.copyOf(beforeFinish);
            if (afterEdit.isEmpty() || beforeFinish.isEmpty()) {
                throw new IllegalArgumentException("Verificação sem comando");
            }
            if (maxReturns < 0 || timeout.isNegative() || timeout.isZero()) {
                throw new IllegalArgumentException("Limites de verificação inválidos: " + maxReturns + ", " + timeout);
            }
        }
    }

    /** Em que momento uma verificação rodou. */
    enum CheckKind {
        AFTER_EDIT,
        BEFORE_FINISH
    }

    /** O que uma verificação decidiu. */
    enum CheckOutcome {
        PASSED,
        /** Falhou, e o agente recebeu o erro para corrigir. */
        RETURNED,
        /** Falhou com as voltas esgotadas: o agente terminou com a verificação vermelha. */
        GAVE_UP
    }

    record CheckRun(CheckKind kind, CheckOutcome outcome, Duration took) {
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
     * @param checks as verificações que rodaram sozinhas, em ordem
     */
    record Result(Outcome outcome, String finalText, Usage usage, String model, String agentVersion, int turns,
            Map<String, List<String>> environment, String failure, List<String> steps, List<String> transcript,
            List<CheckRun> checks) {

        /** Ferramentas que abrem ou alteram arquivos. O caminho de um passo dentro da pasta é sempre relativo. */
        private static final Pattern OUTSIDE = Pattern.compile("(Read|Edit|Write|Glob|Grep) (/|~|\\.\\.(/|$)).*");

        public Result {
            environment = Map.copyOf(environment);
            steps = List.copyOf(steps);
            transcript = List.copyOf(transcript);
            checks = List.copyOf(checks);
        }

        /** Resultado sem verificações. */
        public Result(Outcome outcome, String finalText, Usage usage, String model, String agentVersion, int turns,
                Map<String, List<String>> environment, String failure, List<String> steps, List<String> transcript) {
            this(outcome, finalText, usage, model, agentVersion, turns, environment, failure, steps, transcript,
                    List.of());
        }

        /** Resultado sem passos nem conversa, como o de um agente falso. */
        public Result(Outcome outcome, String finalText, Usage usage, String model, String agentVersion, int turns,
                Map<String, List<String>> environment, String failure) {
            this(outcome, finalText, usage, model, agentVersion, turns, environment, failure, List.of(), List.of());
        }

        public Result withChecks(List<CheckRun> runs) {
            return new Result(outcome, finalText, usage, model, agentVersion, turns, environment, failure, steps,
                    transcript, runs);
        }

        /** Quantas vezes o agente tentou terminar e foi mandado de volta. */
        public long returns() {
            return checks.stream().filter(run -> run.kind() == CheckKind.BEFORE_FINISH
                    && run.outcome() == CheckOutcome.RETURNED).count();
        }

        /** O agente terminou com a verificação do fim verde. Sem verificação registrada, a resposta é não. */
        public boolean finishedGreen() {
            return outcome == Outcome.COMPLETED && checks.stream()
                    .filter(run -> run.kind() == CheckKind.BEFORE_FINISH)
                    .reduce((first, second) -> second)
                    .map(run -> run.outcome() == CheckOutcome.PASSED)
                    .orElse(false);
        }

        /** Tentativas de abrir ou alterar algo fora da pasta de trabalho, recusadas ou não. */
        public List<String> outsideSteps() {
            return steps.stream().filter(step -> OUTSIDE.matcher(step).matches()).toList();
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
