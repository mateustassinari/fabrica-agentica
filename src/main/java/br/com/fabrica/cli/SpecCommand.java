package br.com.fabrica.cli;

import br.com.fabrica.application.Planner;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.SpecDraft;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.Reader;
import java.math.RoundingMode;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
        description = "Lê o projeto, pergunta o que falta no pedido e escreve o rascunho da spec, com a origem de cada "
                + "regra. Não altera o projeto. Sai com 0 se o rascunho ficou pronto e 1 se não ficou.")
public class SpecCommand implements Callable<Integer> {

    private final ObjectProvider<Planner> planner;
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
            description = "Tempo máximo das perguntas e, de novo, do rascunho (padrão: ${DEFAULT-VALUE})")
    private int timeoutMinutes = 10;

    @Option(names = "--max-tokens", defaultValue = "300000",
            description = "Com este gasto, nenhuma etapa nova começa (padrão: ${DEFAULT-VALUE})")
    private long maxTokens = 300_000;

    @Autowired
    public SpecCommand(ObjectProvider<Planner> planner) {
        this(planner, new InputStreamReader(System.in, Charset.defaultCharset()));
    }

    /** Com a entrada explícita, para testar as respostas. */
    SpecCommand(ObjectProvider<Planner> planner, Reader input) {
        this.planner = planner;
        this.input = input;
    }

    @Override
    public Integer call() throws IOException {
        TargetProfile profile = TargetProfile.load(Objects.requireNonNull(target, "obrigatório no picocli"));
        var source = new RepoPort.Source(repository, Objects.requireNonNull(revision, "obrigatório no picocli"),
                profile.directory());
        var request = new Planner.Request(source, text, model, Duration.ofMinutes(timeoutMinutes), maxTokens);
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();

        say(out, "Lendo o projeto para saber o que perguntar...");
        Planner.Asked asked = planner.getObject().ask(request);
        if (!asked.failure().isEmpty()) {
            say(out, "Não deu para fazer as perguntas: " + asked.failure());
            finish(out, asked.cost(), asked.records());
            return 1;
        }
        List<Answer> answers = interview(out, asked.questions());
        if (answers.size() < asked.questions().size()) {
            say(out, "%nA entrada terminou antes da resposta %d. Nada foi escrito.".formatted(answers.size() + 1));
            finish(out, asked.cost(), asked.records());
            return 1;
        }

        say(out, "Escrevendo a spec...");
        Planner.Drafted drafted = planner.getObject().draft(request, asked, answers);
        SpecDraft draft = drafted.draft();
        if (!drafted.failure().isEmpty() || draft == null) {
            say(out, "A spec não ficou pronta: " + drafted.failure());
            if (drafted.file() != null) {
                say(out, "O que foi escrito, fora do formato: " + drafted.file());
            }
            finish(out, drafted.cost(), drafted.records());
            return 1;
        }
        report(out, draft);
        say(out, "Spec: " + drafted.file());
        say(out, "É um rascunho: leia e corrija antes de usar.");
        finish(out, drafted.cost(), drafted.records());
        return 0;
    }

    /** Uma resposta por pergunta; menos que isso se a entrada terminar antes. */
    private List<Answer> interview(PrintWriter out, List<Question> questions) throws IOException {
        List<Answer> answers = new ArrayList<>();
        if (questions.isEmpty()) {
            say(out, "Nenhuma pergunta: o pedido e o projeto respondem tudo.");
            return answers;
        }
        say(out, questions.size() + " pergunta(s). Se não souber responder, aperte Enter: vale a sugestão, marcada como "
                + "suposição.");
        var reader = new BufferedReader(input);
        for (Question question : questions) {
            say(out, "%n%d. %s%n   Sugestão: %s".formatted(answers.size() + 1, question.text(), question.suggestion()));
            out.print("   Resposta: ");
            out.flush();
            String line = reader.readLine();
            if (line == null) {
                return answers;
            }
            answers.add(new Answer(question, line));
        }
        say(out, "");
        return answers;
    }

    private static void report(PrintWriter out, SpecDraft draft) {
        List<SpecDraft.Rule> assumptions = draft.assumptions();
        say(out, draft.rules().size() + " regras, " + assumptions.size() + " com suposição.");
        if (!assumptions.isEmpty()) {
            say(out, "Confira as suposições:");
            assumptions.forEach(rule -> say(out,
                    "  " + rule.id() + " " + rule.text() + " (" + String.join(", ", rule.origins()) + ")"));
        }
        if (!draft.otherAssumptions().isEmpty()) {
            say(out, "E fora das regras:");
            draft.otherAssumptions().forEach(line -> say(out, "  " + line));
        }
    }

    private static void finish(PrintWriter out, Planner.Cost cost, List<Path> records) {
        say(out, "Tokens: %d. Custo pela tabela da API: US$ %s. Tempo do agente: %d s".formatted(cost.tokens(),
                cost.usd().setScale(4, RoundingMode.HALF_UP).toPlainString(), cost.took().toSeconds()));
        records.forEach(record -> say(out, "Registro: " + record));
    }

    private static void say(PrintWriter out, String line) {
        out.println(line);
        out.flush();
    }
}
