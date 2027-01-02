package br.com.fabrica.cli;

import br.com.fabrica.application.SpecWork;
import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunState;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.Reader;
import java.nio.charset.Charset;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code fabrica resume}: continua uma spec de onde parou. */
@Component
@Command(
        name = "resume",
        mixinStandardHelpOptions = true,
        description = "Continua de onde parou: faz as perguntas que faltam, mostra a spec para aprovar ou refaz o passo "
                + "interrompido. Sai com 0 se a spec está aprovada, 3 se espera você e 1 se não deu certo.")
public class ResumeCommand implements Callable<Integer> {

    /** Estados em que o resume tem algo a fazer. */
    static final Set<RunState> OPEN = EnumSet.of(RunState.ASKING, RunState.AWAITING_ANSWERS, RunState.SPECIFYING,
            RunState.AWAITING_SPEC_APPROVAL);

    private final ObjectProvider<SpecWork> work;
    private final ObjectProvider<StatePort> state;
    private final Reader input;

    @Spec
    private @Nullable CommandSpec commandSpec;

    @Parameters(arity = "0..1", paramLabel = "EXECUÇÃO",
            description = "Começo do id, como aparece em fabrica runs. Sem ele, continua a única em aberto")
    private String id = "";

    @Autowired
    public ResumeCommand(ObjectProvider<SpecWork> work, ObjectProvider<StatePort> state) {
        this(work, state, new InputStreamReader(System.in, Charset.defaultCharset()));
    }

    /** Com a entrada explícita, para testar as respostas. */
    ResumeCommand(ObjectProvider<SpecWork> work, ObjectProvider<StatePort> state, Reader input) {
        this.work = work;
        this.state = state;
        this.input = input;
    }

    @Override
    public Integer call() throws IOException {
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        String prefix = id.strip().toLowerCase(Locale.ROOT);
        List<Run> found = state.getObject().all().stream().filter(run -> prefix.isEmpty()
                ? OPEN.contains(run.state()) : run.id().toString().startsWith(prefix)).toList();
        if (found.size() != 1) {
            out.println(found.isEmpty() ? "Nenhuma execução " + (prefix.isEmpty() ? "em aberto" : "começa com " + prefix)
                    : "Mais de uma execução serve. Escolha uma com fabrica resume <id>:");
            found.forEach(run -> out.println("  " + RunsCommand.line(run)));
            out.flush();
            return SpecSession.FAILED;
        }
        Run run = found.getFirst();
        out.println("Pedido: " + run.task());
        return new SpecSession(work.getObject(), new BufferedReader(input), out,
                System.getProperty("user.name", "pessoa")).run(run.id());
    }
}
