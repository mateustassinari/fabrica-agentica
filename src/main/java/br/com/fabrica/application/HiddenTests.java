package br.com.fabrica.application;

import br.com.fabrica.application.port.BuildPort;
import br.com.fabrica.application.port.BuildPort.BuildRun;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Os testes que o agente não escreveu nem viu (ADR 12). Rodam em uma cópia nova, com o código que ele
 * entregou e sem os testes dele, e o resultado nunca volta para ele.
 */
@Service
public class HiddenTests {

    private final RepoPort repo;
    private final CleanBuild cleanBuild;

    public HiddenTests(RepoPort repo, BuildPort build) {
        this.repo = repo;
        this.cleanBuild = new CleanBuild(repo, build);
    }

    /**
     * Os testes escondidos de uma tarefa.
     *
     * @param folders pastas copiadas por cima do alvo, em ordem
     * @param command comando que roda esses testes
     * @param cases quantos casos precisam rodar: menos que isso é um erro na tarefa, e não uma nota
     */
    public record Suite(List<Path> folders, List<String> command, int cases) {

        public Suite {
            folders = List.copyOf(folders);
            command = List.copyOf(command);
            if (folders.isEmpty() || command.isEmpty() || cases <= 0) {
                throw new IllegalArgumentException("Os testes escondidos precisam de pasta, comando e número de casos");
            }
        }
    }

    public enum Outcome {
        PASSED,
        FAILED,
        /** A máquina falhou em todas as tentativas. */
        INCONCLUSIVE
    }

    /**
     * A nota dos testes escondidos.
     *
     * @param run a última execução, com os testes que falharam
     */
    public record Result(Outcome outcome, int passed, BuildRun run) {
    }

    /**
     * Roda os testes escondidos sobre uma entrega.
     *
     * @param tests padrões dos arquivos de teste do alvo; os que o agente criou ou mudou ficam de fora
     */
    public Result run(RepoPort.Source source, RepoPort.Diff delivery, ProtectedPaths tests, Suite suite,
            Duration timeout) {
        List<WorkspacePath> agentTests = tests.touchedBy(delivery.changedFiles());
        BuildRun run = cleanBuild.run(source, workspace -> {
            repo.apply(workspace, delivery.patch(), agentTests);
            suite.folders().forEach(folder -> repo.addFiles(workspace, folder));
        }, suite.command(), timeout).getLast();
        BuildPort.Tests counted = run.tests();
        int passed = counted.total() - counted.failed() - counted.skipped();
        return switch (run.outcome()) {
            case INFRASTRUCTURE -> new Result(Outcome.INCONCLUSIVE, 0, run);
            case RED -> new Result(Outcome.FAILED, passed, run);
            case GREEN -> {
                if (passed != suite.cases()) {
                    throw new IllegalStateException("A tarefa diz que há " + suite.cases()
                            + " testes escondidos, mas " + passed + " rodaram e passaram");
                }
                yield new Result(Outcome.PASSED, passed, run);
            }
        };
    }
}
