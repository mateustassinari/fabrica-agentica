package br.com.fabrica.cli;

import br.com.fabrica.application.SpecWork;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.SpecRequests;
import br.com.fabrica.domain.RunId;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code fabrica spec}: transforma um pedido curto no rascunho de uma spec, perguntando o que falta. */
@Component
@Command(
        name = "spec",
        mixinStandardHelpOptions = true,
        description = "Lê o projeto, pergunta o que falta no pedido, escreve a spec com a origem de cada regra e pede a "
                + "sua aprovação. Não altera o projeto. Você pode parar em qualquer pergunta e continuar depois com "
                + "fabrica resume. Sai com 0 se a spec foi aprovada, 3 se espera você e 1 se não deu certo.")
public class SpecCommand implements Callable<Integer> {

    private final ObjectProvider<SpecWork> work;
    private final Reader input;

    @Spec
    private @Nullable CommandSpec commandSpec;

    @Parameters(paramLabel = "PEDIDO", description = "O que você quer, em uma frase, entre aspas")
    private String text = "";

    @Option(names = "--target", required = true, description = "Arquivo do alvo, em config/targets")
    private @Nullable Path target;

    @Option(names = "--repo", defaultValue = ".", description = "Repositório do alvo (padrão: ${DEFAULT-VALUE})")
    private String repository = ".";

    @Option(names = "--revision", required = true, description = "Tag, branch ou commit de partida")
    private @Nullable String revision;

    @Option(names = "--model", defaultValue = "claude-sonnet-5-5", description = "Modelo (padrão: ${DEFAULT-VALUE})")
    private String model = "claude-sonnet-5-5";

    @Option(names = "--timeout-minutes", defaultValue = "10",
            description = "Tempo máximo de cada passo do agente (padrão: ${DEFAULT-VALUE})")
    private int timeoutMinutes = 10;

    @Option(names = "--max-tokens", defaultValue = "600000",
            description = "Limite somado, com as reescritas (padrão: ${DEFAULT-VALUE})")
    private long maxTokens = 600_000;

    @Autowired
    public SpecCommand(ObjectProvider<SpecWork> work) {
        this(work, new InputStreamReader(System.in, Charset.defaultCharset()));
    }

    /** Com a entrada explícita, para testar as respostas. */
    SpecCommand(ObjectProvider<SpecWork> work, Reader input) {
        this.work = work;
        this.input = input;
    }

    @Override
    public Integer call() throws IOException {
        TargetProfile profile = TargetProfile.load(Objects.requireNonNull(target, "obrigatório no picocli"));
        // Caminho completo: o resume pode ser chamado de outra pasta.
        String origin = Files.isDirectory(Path.of(repository))
                ? Path.of(repository).toAbsolutePath().normalize().toString() : repository;
        var source = new RepoPort.Source(origin, Objects.requireNonNull(revision, "obrigatório no picocli"),
                profile.directory());
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        SpecWork specs = work.getObject();
        RunId id = specs.start(text,
                new SpecRequests.Order(source, model, Duration.ofMinutes(timeoutMinutes), maxTokens)).id();
        out.println("Execução " + RunLabels.shortId(id));
        return new SpecSession(specs, new BufferedReader(input), out, System.getProperty("user.name", "pessoa")).run(id);
    }
}
