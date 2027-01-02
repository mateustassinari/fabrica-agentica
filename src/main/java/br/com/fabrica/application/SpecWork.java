package br.com.fabrica.application;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.SpecArchive;
import br.com.fabrica.application.port.SpecRequests;
import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.Limits;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.Reading;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.domain.SpecDraft;
import br.com.fabrica.domain.Spent;
import br.com.fabrica.domain.StepResult;
import br.com.fabrica.domain.StepResult.Answered;
import br.com.fabrica.domain.StepResult.Approved;
import br.com.fabrica.domain.StepResult.Prepared;
import br.com.fabrica.domain.StepResult.QuestionsReady;
import br.com.fabrica.domain.StepResult.Rejected;
import br.com.fabrica.domain.StepResult.SecurityViolated;
import br.com.fabrica.domain.StepResult.SpecEdited;
import br.com.fabrica.domain.StepResult.SpecWritten;
import br.com.fabrica.domain.StepResult.StepInterrupted;
import br.com.fabrica.domain.Workflow;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * Leva um pedido até a spec aprovada (ADR 15). Cada método faz um passo e grava o resultado antes de
 * voltar: entre um e outro, o processo pode cair ou a pessoa pode sair, e o próximo comando continua.
 *
 * <p>O conteúdo é gravado antes do estado. Se a queda vier no meio, o passo é refeito, e nunca existe um
 * estado que aponte para algo que não foi guardado.
 */
@Service
@Lazy
public class SpecWork {

    /** Tempo de trabalho do agente, somado. A espera pela pessoa não conta. */
    static final Duration MAX_TIME = Duration.ofHours(1);

    /** Rodadas de perguntas que a Fábrica faz sem a pessoa pedir (ADR 16). */
    public static final int AUTOMATIC_ROUNDS = 2;

    private final StatePort state;
    private final SpecRequests requests;
    private final SpecArchive archive;
    private final Planner planner;
    private final RepoPort repo;
    private final Clock clock;

    public SpecWork(StatePort state, SpecRequests requests, SpecArchive archive, Planner planner, RepoPort repo,
            Clock clock) {
        this.state = state;
        this.requests = requests;
        this.archive = archive;
        this.planner = planner;
        this.repo = repo;
        this.clock = clock;
    }

    /**
     * O que um passo do Planner fez.
     *
     * @param failure por que o passo não deu certo; vazio se deu
     * @param draft arquivo do rascunho que ficou fora do formato; vazio se não há
     */
    public record Step(Run run, String failure, Planner.Cost cost, List<Path> records, List<Path> draft) {

        public Step {
            records = List.copyOf(records);
            draft = List.copyOf(draft);
        }
    }

    /** Guarda o pedido. Nenhum modelo é chamado ainda. */
    public Run start(String text, SpecRequests.Order order) {
        if (text.isBlank()) {
            throw new IllegalArgumentException("O pedido está vazio");
        }
        RepoPort.Source source = order.source();
        var fixed = new RepoPort.Source(source.repository(), repo.commit(source), source.directory());
        var id = RunId.random();
        requests.create(id, new SpecRequests.Order(fixed, order.model(), order.stageTimeout(), order.maxTokens()));
        var created = Run.start(id, text.strip(), Instant.now(clock));
        state.save(created);
        return advance(created.run(), new Prepared(Spent.NOTHING));
    }

    public Run find(RunId id) {
        return state.find(id).orElseThrow(() -> new IllegalArgumentException("Execução não existe: " + id));
    }

    /** Reserva a execução: dois comandos nela gastariam tokens em dobro. */
    public SpecArchive.Lock lock(RunId id) {
        return archive.lock(id);
    }

    /** Faz o passo do Planner que a execução espera: preparar as perguntas ou escrever a spec. */
    public Step step(RunId id) {
        Run run = find(id);
        return switch (run.state()) {
            case ASKING -> ask(run);
            case SPECIFYING -> write(run);
            default -> throw new IllegalStateException("Nada para o Planner fazer em " + run.state());
        };
    }

    private Step ask(Run run) {
        List<SpecRequests.Item> items = requests.interview(run.id());
        int last = lastRound(items);
        // Com a última rodada toda respondida, esta é a próxima. Senão, ela parou no meio e é refeita.
        int round = items.stream().allMatch(item -> item.answer() != null) ? last + 1 : last;
        List<Answer> answers = items.stream().filter(item -> item.round() < round).map(SpecRequests.Item::answer)
                .filter(Objects::nonNull).toList();
        Planner.Stage<List<Question>> stage = round == 1 ? planner.ask(request(run))
                : planner.askAgain(request(run), answers, round > AUTOMATIC_ROUNDS);
        List<Question> questions = stage.value();
        if (!stage.succeeded() || questions == null) {
            return failed(run, stage, List.of());
        }
        requests.saveQuestions(run.id(), round, questions);
        return done(advance(run, new QuestionsReady(questions.size(), spent(stage))), stage);
    }

    private Step write(Run run) {
        List<Answer> answers = answers(run.id());
        archive.saveInterview(run.id(), run.task(), answers);
        Planner.Correction correction = requests.lastCorrection(run.id())
                .map(comment -> new Planner.Correction(spec(run.id()).text(), comment)).orElse(null);
        Planner.Stage<SpecDraft> stage = planner.draft(request(run), answers, correction);
        SpecDraft draft = stage.value();
        if (!stage.succeeded() || draft == null) {
            return failed(run, stage, draft == null ? List.of() : List.of(archive.saveDraft(run.id(), draft.text())));
        }
        archive.saveSpec(run.id(), draft.text());
        return done(advance(run, new SpecWritten(ContentHash.of(draft.text()), spent(stage))), stage);
    }

    /** O gasto entra na conta mesmo quando o passo falha. */
    private Step failed(Run run, Planner.Stage<?> stage, List<Path> draft) {
        StepResult result = stage.violation() ? new SecurityViolated(stage.failure(), spent(stage))
                : new StepInterrupted(stage.failure(), spent(stage));
        return new Step(advance(run, result), stage.failure(), stage.cost(), stage.records(), draft);
    }

    private static Step done(Run run, Planner.Stage<?> stage) {
        return new Step(run, "", stage.cost(), stage.records(), List.of());
    }

    public List<SpecRequests.Item> interview(RunId id) {
        return requests.interview(id);
    }

    /** Guarda uma resposta. As que já foram dadas não se perdem se a pessoa parar no meio. */
    public void answer(RunId id, int number, Answer answer) {
        if (find(id).state() != RunState.AWAITING_ANSWERS) {
            throw new IllegalStateException("A execução não espera respostas");
        }
        requests.saveAnswer(id, number, answer);
    }

    /** Quantas rodadas de perguntas já foram feitas. */
    public int rounds(RunId id) {
        return lastRound(requests.interview(id));
    }

    private static int lastRound(List<SpecRequests.Item> items) {
        return items.stream().mapToInt(SpecRequests.Item::round).max().orElse(0);
    }

    /**
     * Todas as perguntas têm resposta.
     *
     * @param askMore o Planner vê se ainda há o que perguntar; senão, escreve a spec
     */
    public Run finishAnswers(RunId id, boolean askMore) {
        answers(id);
        return advance(find(id), new Answered(askMore));
    }

    /** A spec como está agora no arquivo, com o que a pessoa editou. */
    public SpecArchive.Saved spec(RunId id) {
        return archive.latest(id).orElseThrow(() -> new IllegalStateException("A execução ainda não tem spec: " + id));
    }

    /** O que, no texto atual da spec, está fora do formato. Não impede a aprovação: a palavra final é da pessoa. */
    public List<String> formatProblems(RunId id) {
        return read(id).problems();
    }

    public SpecDraft draft(RunId id) {
        return read(id).value();
    }

    private Reading<SpecDraft> read(RunId id) {
        return SpecDraft.read(spec(id).text(), answers(id), requests.lastCorrection(id).isPresent());
    }

    /**
     * Confere se a pessoa mudou o arquivo da spec. Se mudou, a versão que vale é a nova, e uma aprovação
     * dada antes cai (constituição, F8).
     */
    public Run noticeEdits(RunId id) {
        Run run = find(id);
        var current = ContentHash.of(spec(id).text());
        return current.equals(run.progress().spec()) ? run : advance(run, new SpecEdited(current));
    }

    /** Aprova o texto exato que está no arquivo agora. */
    public Run approve(RunId id, String approver) {
        Run run = find(id);
        mustAwaitApproval(run);
        var current = ContentHash.of(spec(id).text());
        if (!current.equals(run.progress().spec())) {
            run = advance(run, new SpecEdited(current));
        }
        return advance(run, new Approved(new Approval(Gate.SPEC, current, approver, Instant.now(clock))));
    }

    /** Recusa a spec. O motivo volta para o Planner, com o texto que está no arquivo. */
    public Run reject(RunId id, String comment) {
        mustAwaitApproval(find(id));
        var rejected = new Rejected(comment.strip());
        Run run = noticeEdits(id);
        requests.saveCorrection(id, rejected.comment());
        return advance(run, rejected);
    }

    private static void mustAwaitApproval(Run run) {
        if (run.state() != RunState.AWAITING_SPEC_APPROVAL) {
            throw new IllegalStateException("A execução não espera aprovação da spec: está em " + run.state());
        }
    }

    /** Quanto ainda dá para gastar nesta execução. */
    public long tokensLeft(RunId id) {
        return Math.max(0, order(id).maxTokens() - find(id).progress().spent().tokens());
    }

    private List<Answer> answers(RunId id) {
        List<Answer> answers = new ArrayList<>();
        for (SpecRequests.Item item : requests.interview(id)) {
            Answer answer = item.answer();
            if (answer == null) {
                throw new IllegalStateException("Ainda falta resposta: " + item.question().text());
            }
            answers.add(answer);
        }
        return answers;
    }

    private Planner.Request request(Run run) {
        SpecRequests.Order order = order(run.id());
        return new Planner.Request(order.source(), run.task(), order.model(), order.stageTimeout(),
                tokensLeft(run.id()));
    }

    private SpecRequests.Order order(RunId id) {
        return requests.find(id)
                .orElseThrow(() -> new IllegalStateException("O pedido da execução não foi guardado: " + id));
    }

    private static Spent spent(Planner.Stage<?> stage) {
        return new Spent(stage.cost().tokens(), stage.cost().took());
    }

    private Run advance(Run run, StepResult result) {
        // As correções de código são de outra parte do fluxo: aqui, só tokens e tempo importam.
        var limits = new Limits(0, order(run.id()).maxTokens(), MAX_TIME);
        var transition = new Workflow(limits).advance(run, result, Instant.now(clock));
        state.save(transition);
        return transition.run();
    }
}
