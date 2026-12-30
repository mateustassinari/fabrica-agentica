package br.com.fabrica.application;

import br.com.fabrica.application.port.BuildPort;
import br.com.fabrica.application.port.BuildPort.BuildOutcome;
import br.com.fabrica.application.port.BuildPort.BuildRun;
import br.com.fabrica.application.port.RepoPort;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Roda um build em uma cópia nova do alvo e repete, em outra cópia, quando a falha é da máquina (ADR 11). */
final class CleanBuild {

    /** O build e mais duas tentativas. */
    static final int MAX_ATTEMPTS = 3;

    private final RepoPort repo;
    private final BuildPort build;

    CleanBuild(RepoPort repo, BuildPort build) {
        this.repo = repo;
        this.build = build;
    }

    /**
     * Devolve todas as tentativas, em ordem. A última é a que vale: falha da máquina nela quer dizer que
     * nenhuma deu resposta sobre o código.
     *
     * @param prepare monta na cópia o que vai ser conferido
     */
    List<BuildRun> run(RepoPort.Source source, Consumer<Path> prepare, List<String> command, Duration timeout) {
        List<BuildRun> runs = new ArrayList<>();
        do {
            Path workspace = repo.checkout(source);
            try {
                prepare.accept(workspace);
                runs.add(build.run(workspace, command, timeout));
            } finally {
                repo.discard(workspace);
            }
        } while (runs.getLast().outcome() == BuildOutcome.INFRASTRUCTURE && runs.size() < MAX_ATTEMPTS);
        return runs;
    }
}
