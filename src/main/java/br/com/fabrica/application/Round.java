package br.com.fabrica.application;

import br.com.fabrica.application.Attempt.Grade;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.RoundArchive;
import br.com.fabrica.application.port.VerificationArchive;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.ProtectedPaths;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * A rodada (ADR 12): a mesma tarefa, várias vezes, cada uma do zero. Uma tentativa acerta quando o
 * Verificador aprova e todos os testes escondidos passam.
 */
@Service
public class Round {

    /** Depois de tantas tentativas seguidas sem avaliação, a rodada para: a máquina precisa de alguém. */
    static final int MAX_UNEVALUATED_IN_A_ROW = 3;

    private static final int ID_LENGTH = 12;

    private final SoloTask soloTask;
    private final Verifier verifier;
    private final HiddenTests hiddenTests;
    private final RepoPort repo;
    private final AgentPort agent;
    private final VerificationArchive verifications;
    private final RoundArchive rounds;

    public Round(SoloTask soloTask, Verifier verifier, HiddenTests hiddenTests, RepoPort repo, AgentPort agent,
            VerificationArchive verifications, RoundArchive rounds) {
        this.soloTask = soloTask;
        this.verifier = verifier;
        this.hiddenTests = hiddenTests;
        this.repo = repo;
        this.agent = agent;
        this.verifications = verifications;
        this.rounds = rounds;
    }

    /**
     * Pedido de rodada.
     *
     * @param task nome da tarefa, para o placar
     * @param work o que o agente recebe em cada tentativa
     * @param tests padrões dos arquivos de teste do alvo
     * @param build build completo, do Verificador
     * @param times quantas tentativas avaliadas a rodada precisa ter
     * @param buildTimeout tempo máximo do build do Verificador e dos testes escondidos
     */
    public record Request(String task, SoloTask.Request work, ProtectedPaths tests, List<String> build,
            HiddenTests.Suite hidden, int times, Duration buildTimeout) {

        public Request {
            build = List.copyOf(build);
            if (times <= 0) {
                throw new IllegalArgumentException("A rodada precisa de pelo menos uma tentativa: " + times);
            }
        }
    }

    /**
     * Como a rodada ficou.
     *
     * @param stopped por que parou antes do fim; vazio se terminou
     */
    public record Outcome(RoundArchive.Settings settings, List<Attempt> attempts, String stopped) {

        public Outcome {
            attempts = List.copyOf(attempts);
        }

        public boolean complete() {
            return stopped.isEmpty();
        }
    }

    /**
     * Faz as tentativas que faltam. Com a mesma configuração, continua a rodada que já existe.
     *
     * @param progress recebe cada tentativa assim que ela termina
     */
    public Outcome run(Request request, Consumer<Attempt> progress) {
        String commit = repo.commit(request.work().source());
        var settings = new RoundArchive.Settings(id(request, commit), request.task(), request.work().model(), commit,
                request.hidden().cases());
        SoloTask.Request work = request.work().from(new RepoPort.Source(request.work().source().repository(), commit,
                request.work().source().directory()));
        try (RoundArchive.Journal journal = rounds.open(settings)) {
            List<Attempt> attempts = new ArrayList<>(journal.attempts());
            int unevaluated = 0;
            while (attempts.stream().filter(Attempt::counts).count() < request.times()) {
                int number = attempts.size() + 1;
                journal.started(number);
                Graded graded = attempt(number, request, work);
                journal.finished(graded.attempt(), graded.hiddenLog());
                attempts.add(graded.attempt());
                progress.accept(graded.attempt());
                if (graded.usageLimit()) {
                    return new Outcome(settings, attempts, "O limite de uso da conta acabou");
                }
                unevaluated = graded.attempt().counts() ? 0 : unevaluated + 1;
                if (unevaluated == MAX_UNEVALUATED_IN_A_ROW) {
                    return new Outcome(settings, attempts, unevaluated + " tentativas seguidas sem avaliação");
                }
            }
            return new Outcome(settings, attempts, "");
        }
    }

    private record Graded(Attempt attempt, String hiddenLog, boolean usageLimit) {
    }

    private Graded attempt(int number, Request request, SoloTask.Request work) {
        SoloTask.Outcome outcome = soloTask.run(work);
        Trial trial = outcome.trial();
        AgentPort.Result result = trial.result();
        if (result.outcome() != AgentPort.Outcome.COMPLETED) {
            // O agente que gastou todo o tempo errou. As outras falhas são do programa ou da conta.
            boolean timedOut = result.outcome() == AgentPort.Outcome.FAILED
                    && trial.took().compareTo(work.timeout()) >= 0;
            return new Graded(grade(number, trial, timedOut ? Grade.FAILURE : Grade.NOT_EVALUATED, 0,
                    List.of(result.failure())), "", result.outcome() == AgentPort.Outcome.USAGE_LIMIT);
        }

        Verification verification = verifier.verify(new Verifier.Request(work.source(), trial.diff().patch(),
                work.protectedPaths(), request.tests(), request.build(), request.buildTimeout()));
        verifications.save(outcome.record(), verification);
        if (verification.verdict() != Verification.Verdict.APPROVED) {
            Grade grade = verification.verdict() == Verification.Verdict.REJECTED ? Grade.FAILURE : Grade.NOT_EVALUATED;
            return new Graded(grade(number, trial, grade, 0, verification.reasons()), "", false);
        }

        HiddenTests.Result hidden = hiddenTests.run(work.source(), trial.diff(), request.tests(), request.hidden(),
                request.buildTimeout());
        Grade grade = switch (hidden.outcome()) {
            case PASSED -> Grade.SUCCESS;
            case FAILED -> Grade.FAILURE;
            case INCONCLUSIVE -> Grade.NOT_EVALUATED;
        };
        return new Graded(grade(number, trial, grade, hidden.passed(), hidden.run().problems()), hidden.run().log(), false);
    }

    private static Attempt grade(int number, Trial trial, Grade grade, int hiddenPassed, List<String> reasons) {
        AgentPort.Result result = trial.result();
        return new Attempt(number, grade, trial.id().toString(), hiddenPassed, result.usage().totalTokens(),
                result.usage().costUsd(), trial.took(), result.returns(), reasons);
    }

    /**
     * Tudo o que pode mudar o resultado entra na conta: com qualquer diferença, a rodada é outra. Resultados
     * de configurações diferentes nunca se misturam.
     */
    private String id(Request request, String commit) {
        SoloTask.Request work = request.work();
        List<String> parts = new ArrayList<>(List.of(request.task(), commit, String.valueOf(work.source().directory()),
                work.spec(), SoloTask.instructions(work.checks()), work.commands().toString(), work.checks().toString(),
                work.protectedPaths().toString(), work.model(), work.timeout().toString(), request.tests().toString(),
                request.build().toString(), request.buildTimeout().toString(), request.hidden().command().toString(),
                String.valueOf(request.hidden().cases()), agent.setup()));
        request.hidden().folders().forEach(folder -> parts.addAll(contents(folder)));
        // O tamanho de cada parte evita que duas configurações diferentes virem o mesmo texto.
        String text = String.join("\n", parts.stream().map(part -> part.length() + ":" + part).toList());
        return ContentHash.of(text).hex().substring(0, ID_LENGTH);
    }

    private static List<String> contents(Path folder) {
        try (Stream<Path> walk = Files.walk(folder)) {
            List<String> contents = new ArrayList<>();
            for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                contents.add(folder.relativize(file).toString());
                contents.add(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1));
            }
            return contents;
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler os testes escondidos", e);
        }
    }
}
