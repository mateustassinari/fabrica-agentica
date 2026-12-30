package br.com.fabrica.cli;

import br.com.fabrica.application.port.RoundArchive;
import java.io.PrintWriter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/** {@code fabrica score}: o placar de todas as rodadas guardadas. */
@Component
@Command(
        name = "score",
        mixinStandardHelpOptions = true,
        description = "Mostra o placar de todas as rodadas guardadas, em Markdown. Não roda nada.")
public class ScoreCommand implements Callable<Integer> {

    private final ObjectProvider<RoundArchive> rounds;

    @Spec
    private @Nullable CommandSpec commandSpec;

    public ScoreCommand(ObjectProvider<RoundArchive> rounds) {
        this.rounds = rounds;
    }

    @Override
    public Integer call() {
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        List<RoundArchive.Saved> saved = rounds.getObject().list();
        if (saved.isEmpty()) {
            out.printf("Nenhuma rodada guardada%n");
            out.flush();
        } else {
            Scoreboard.print(out, saved);
        }
        return 0;
    }
}
