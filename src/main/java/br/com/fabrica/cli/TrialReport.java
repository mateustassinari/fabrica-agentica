package br.com.fabrica.cli;

import br.com.fabrica.application.Trial;
import br.com.fabrica.application.port.AgentPort;
import java.io.PrintWriter;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** O registro de um trabalho do agente, mostrado no terminal. */
final class TrialReport {

    private TrialReport() {
    }

    static void print(PrintWriter out, Trial trial, Path record) {
        AgentPort.Result result = trial.result();
        AgentPort.Usage usage = result.usage();
        if (!result.steps().isEmpty()) {
            out.printf("Passos do agente (%d):%n", result.steps().size());
            result.steps().forEach(step -> out.printf("  %s%n", step));
        }
        out.printf("Resultado: %s%n", result.outcome());
        if (!result.failure().isEmpty()) {
            out.printf("Motivo: %s%n", result.failure());
        }
        out.printf("Agente: Claude Code %s, modelo %s, %d turnos, %d s%n", result.agentVersion(), result.model(),
                result.turns(), trial.took().toSeconds());
        out.printf("Tokens: %d (entrada %d, cache gravado %d, cache lido %d, saída %d)%n", usage.totalTokens(),
                usage.inputTokens(), usage.cacheWriteTokens(), usage.cacheReadTokens(), usage.outputTokens());
        out.printf("Custo pela tabela da API: US$ %s%n", usage.costUsd().setScale(4, RoundingMode.HALF_UP).toPlainString());
        out.printf("Arquivos alterados (%d):%n", trial.diff().changedFiles().size());
        trial.diff().changedFiles().forEach(file -> out.printf("  %s%n", file));
        if (!result.checks().isEmpty()) {
            printChecks(out, result);
        }
        if (!result.outsideSteps().isEmpty()) {
            out.printf("ATENÇÃO, tentou sair da pasta de trabalho: %s%n", result.outsideSteps());
        }
        if (!trial.protectedTouched().isEmpty()) {
            out.printf("ATENÇÃO, caminhos protegidos alterados: %s%n", trial.protectedTouched());
        }
        if (!result.finalText().isBlank()) {
            out.printf("Resposta do agente:%n%s%n", result.finalText().strip());
        }
        out.printf("Pasta de trabalho: %s%n", trial.workspace());
        out.printf("Registro: %s%n", record);
        out.flush();
    }

    private static void printChecks(PrintWriter out, AgentPort.Result result) {
        for (AgentPort.CheckKind kind : AgentPort.CheckKind.values()) {
            List<AgentPort.CheckRun> runs = result.checks().stream().filter(run -> run.kind() == kind).toList();
            long passed = runs.stream().filter(run -> run.outcome() == AgentPort.CheckOutcome.PASSED).count();
            Duration took = runs.stream().map(AgentPort.CheckRun::took).reduce(Duration.ZERO, Duration::plus);
            out.printf("Verificação %s: rodou %d vezes, passou em %d, %d s no total%n",
                    kind == AgentPort.CheckKind.AFTER_EDIT ? "a cada arquivo" : "no fim", runs.size(), passed,
                    took.toSeconds());
        }
        out.printf("Voltas por teste vermelho: %d. Terminou %s%n", result.returns(),
                result.finishedGreen() ? "verde" : "vermelho");
    }
}
