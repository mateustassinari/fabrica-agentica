package br.com.fabrica.cli;

import br.com.fabrica.application.Planner;
import br.com.fabrica.application.SpecWork;
import br.com.fabrica.application.port.SpecArchive;
import br.com.fabrica.application.port.SpecRequests;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.domain.SpecDraft;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * A conversa no terminal, do pedido à spec aprovada. Começa de onde a execução estiver e vai até ela
 * precisar parar; a pessoa pode sair em qualquer pergunta.
 */
final class SpecSession {

    static final int APPROVED = 0;
    static final int FAILED = 1;
    static final int WAITING = 3;

    /** Comandos da pessoa no meio das perguntas. Com barra, para não parecerem uma resposta. */
    private static final String STOP = "/fim";
    private static final String MORE = "/mais";

    private final SpecWork work;
    private final BufferedReader input;
    private final PrintWriter out;
    private final String approver;

    SpecSession(SpecWork work, BufferedReader input, PrintWriter out, String approver) {
        this.work = work;
        this.input = input;
        this.out = out;
        this.approver = approver;
    }

    /** Devolve o código de saída do comando. */
    int run(RunId id) throws IOException {
        try (SpecArchive.Lock ignored = work.lock(id)) {
            while (true) {
                Integer exit = advance(id);
                if (exit != null) {
                    return exit;
                }
            }
        }
    }

    /** Um passo. {@code null} quando há mais o que fazer agora. */
    private @Nullable Integer advance(RunId id) throws IOException {
        Run run = work.find(id);
        return switch (run.state()) {
            case ASKING -> {
                int rounds = work.rounds(id);
                say(rounds == 0 ? "Lendo o projeto para saber o que perguntar..."
                        : rounds < SpecWork.AUTOMATIC_ROUNDS ? "Vendo se as respostas abriram outra dúvida..."
                        : "Procurando mais dúvidas...");
                Integer exit = step(id);
                if (exit == null && work.find(id).state() == RunState.SPECIFYING) {
                    say("Nenhuma dúvida a mais.");
                }
                yield exit;
            }
            case AWAITING_ANSWERS -> interview(id) ? null : pause(id);
            case SPECIFYING -> {
                say("Escrevendo a spec...");
                yield step(id);
            }
            case AWAITING_SPEC_APPROVAL -> decide(id);
            case PLANNING -> {
                if (work.noticeEdits(id).state() == RunState.AWAITING_SPEC_APPROVAL) {
                    say("A spec mudou depois de aprovada: a aprovação não vale mais.");
                    yield null;
                }
                say("Spec aprovada: " + work.spec(id).file());
                yield APPROVED;
            }
            default -> {
                say("Esta execução não está na parte da spec: " + RunLabels.of(run.state()));
                yield FAILED;
            }
        };
    }

    private @Nullable Integer step(RunId id) {
        SpecWork.Step step = work.step(id);
        Planner.Cost cost = step.cost();
        say("  %d tokens, US$ %s pela tabela da API, %d s. Restam %d tokens.".formatted(cost.tokens(),
                cost.usd().setScale(4, RoundingMode.HALF_UP).toPlainString(), cost.took().toSeconds(),
                work.tokensLeft(id)));
        step.records().forEach(record -> say("  Registro: " + record));
        if (!step.failure().isEmpty()) {
            say("Não deu certo: " + step.failure());
            step.draft().forEach(file -> say("O que foi escrito, fora do formato: " + file));
            if (!step.run().state().isTerminal()) {
                say("Nada se perdeu. Para tentar de novo: " + resume(id));
            }
            return FAILED;
        }
        if (step.run().state().isTerminal()) {
            say("A execução terminou: " + RunLabels.of(step.run().state()));
            return FAILED;
        }
        return null;
    }

    /** Faz as perguntas que faltam. {@code false} se a entrada terminou antes. */
    private boolean interview(RunId id) throws IOException {
        List<SpecRequests.Item> items = work.interview(id);
        if (items.stream().allMatch(item -> item.answer() != null)) {
            return finishRound(id);
        }
        int round = work.rounds(id);
        long missing = items.stream().filter(item -> item.answer() == null).count();
        boolean newRound = items.stream().noneMatch(item -> item.round() == round && item.answer() != null);
        say((newRound ? (round == 1 ? "" : "Mais ") + missing + " pergunta(s)."
                : "Falta responder " + missing + " de " + items.size() + " perguntas.")
                + " Se não souber responder, aperte Enter: vale a sugestão, marcada como suposição. Para parar de "
                + "responder e ir para a spec, digite " + STOP + ".");
        for (int number = 1; number <= items.size(); number++) {
            SpecRequests.Item item = items.get(number - 1);
            if (item.answer() != null) {
                continue;
            }
            Question question = item.question();
            say("%n%d. %s%n   Sugestão: %s".formatted(number, question.text(), question.suggestion()));
            String line = prompt("   Resposta: ");
            if (line == null) {
                return false;
            }
            if (line.strip().equalsIgnoreCase(STOP)) {
                stopAsking(id, items, number);
                return true;
            }
            work.answer(id, number, new Answer(question, line));
        }
        say("");
        return finishRound(id);
    }

    /** O que falta vira "não sei", e a spec é escrita sem outra rodada. */
    private void stopAsking(RunId id, List<SpecRequests.Item> items, int from) {
        int missing = 0;
        for (int number = from; number <= items.size(); number++) {
            if (items.get(number - 1).answer() == null) {
                work.answer(id, number, new Answer(items.get(number - 1).question(), ""));
                missing++;
            }
        }
        say("%nCerto. %d pergunta(s) sem resposta: vale a sugestão, marcada como suposição.".formatted(missing));
        work.finishAnswers(id, false);
    }

    /** Depois das rodadas automáticas, quem decide se há mais perguntas é a pessoa. */
    private boolean finishRound(RunId id) throws IOException {
        if (work.rounds(id) < SpecWork.AUTOMATIC_ROUNDS) {
            work.finishAnswers(id, true);
            return true;
        }
        while (true) {
            String line = prompt("Enter para escrever a spec, ou " + MORE + " para mais perguntas: ");
            if (line == null) {
                return false;
            }
            if (line.isBlank() || line.strip().equalsIgnoreCase(STOP)) {
                work.finishAnswers(id, false);
                return true;
            }
            if (line.strip().equalsIgnoreCase(MORE)) {
                work.finishAnswers(id, true);
                return true;
            }
            say("Não entendi: " + line.strip());
        }
    }

    /** Mostra a spec e pede a decisão. */
    private @Nullable Integer decide(RunId id) throws IOException {
        SpecArchive.Saved spec = work.spec(id);
        say("%n%s".formatted(spec.text().strip()));
        say("%n----------".formatted());
        assumptions(work.draft(id));
        say("Arquivo: " + spec.file());
        say("Você pode corrigir o arquivo antes de responder. A aprovação vale para o texto que estiver nele.");
        if (work.tokensLeft(id) == 0) {
            say("ATENÇÃO: os tokens acabaram. Se você recusar, a spec não pode ser reescrita.");
        }
        while (true) {
            String line = prompt("Aprovar? [s] sim, [n] não, Enter para decidir depois: ");
            if (line == null || line.isBlank()) {
                return pause(id);
            }
            switch (line.strip().toLowerCase(Locale.ROOT)) {
                case "s", "sim" -> {
                    return approve(id, spec);
                }
                case "n", "não", "nao" -> {
                    String comment = prompt("O que precisa mudar? ");
                    if (comment == null || comment.isBlank()) {
                        say("Sem um motivo, o Planner não sabe o que mudar. A spec não foi recusada.");
                        continue;
                    }
                    work.reject(id, comment);
                    return null;
                }
                default -> say("Não entendi: " + line.strip());
            }
        }
    }

    private @Nullable Integer approve(RunId id, SpecArchive.Saved shown) {
        Run run = work.approve(id, approver);
        if (!work.spec(id).text().equals(shown.text())) {
            say("O arquivo mudou desde que a spec foi mostrada: a aprovação vale para o texto novo.");
        }
        List<String> problems = work.formatProblems(id);
        if (!problems.isEmpty()) {
            say("Avisos de formato, que não impedem a aprovação:");
            problems.forEach(problem -> say("  " + problem));
        }
        if (run.state().isTerminal()) {
            say("A execução terminou: " + RunLabels.of(run.state()) + ". A spec aprovada continua em " + shown.file());
            return FAILED;
        }
        return null;
    }

    private void assumptions(SpecDraft draft) {
        List<SpecDraft.Rule> assumptions = draft.assumptions();
        say(draft.rules().size() + " regras, " + assumptions.size() + " com suposição.");
        if (!assumptions.isEmpty()) {
            say("Confira as suposições:");
            assumptions.forEach(rule -> say(
                    "  " + rule.id() + " " + rule.text() + " (" + String.join(", ", rule.origins()) + ")"));
        }
        if (!draft.otherAssumptions().isEmpty()) {
            say("E fora das regras:");
            draft.otherAssumptions().forEach(line -> say("  " + line));
        }
    }

    private int pause(RunId id) {
        say("%nParado, esperando você. Para continuar: %s".formatted(resume(id)));
        return WAITING;
    }

    private static String resume(RunId id) {
        return "fabrica resume " + RunLabels.shortId(id);
    }

    private @Nullable String prompt(String text) throws IOException {
        out.print(text);
        out.flush();
        return input.readLine();
    }

    private void say(String line) {
        out.println(line);
        out.flush();
    }
}
