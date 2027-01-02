package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import br.com.fabrica.fake.SpecSamples;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlannerTest {

    private static final Question QUESTION = new Question("Pode repetir o nome?", "não");
    private static final List<Answer> UNKNOWN = List.of(new Answer(QUESTION, "não sei"));
    private static final long ENOUGH = 300_000;

    @TempDir
    private Path temp;

    private final FakeAgent agent = new FakeAgent();
    private final List<Trial> trials = new ArrayList<>();

    @Test
    void requestBecomesQuestionsAndThenASpec() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION).writes(Role.PLANNER, Map.of(), SpecSamples.SPEC);

        var asked = planner().ask(request(ENOUGH));
        var drafted = planner().draft(request(ENOUGH), UNKNOWN, null);

        assertThat(asked.value()).containsExactly(QUESTION);
        assertThat(drafted.succeeded()).isTrue();
        assertThat(drafted.value().text()).isEqualTo(SpecSamples.SPEC);
        assertThat(drafted.cost().tokens()).isEqualTo(6_300);
        assertThat(drafted.records()).hasSize(1);
    }

    @Test
    void secondRoundReceivesTheAnswersAndAsksLess() {
        agent.writes(Role.PLANNER, Map.of(), (SpecSamples.QUESTION + "\n").repeat(4))
                .writes(Role.PLANNER, Map.of(), "SEM PERGUNTAS");

        var asked = planner().askAgain(request(ENOUGH), List.of(new Answer(QUESTION, "não, e ela tem um código")), false);

        assertThat(asked.value()).isEmpty();
        assertThat(agent.requests().getFirst().task()).contains("não, e ela tem um código");
        assertThat(agent.requests().getLast().task()).contains("São 4 perguntas, e o máximo é 3");
    }

    /** Quem escreve a spec precisa saber o que a pessoa não respondeu. */
    @Test
    void unansweredQuestionReachesTheAgentAsAnAssumption() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.SPEC);

        planner().draft(request(ENOUGH), UNKNOWN, null);

        assertThat(agent.requests().getLast().task()).contains("quero cadastrar categorias", "Pode repetir o nome?",
                "Sugestão: não", "não soube responder", "Cite como: suposição 1");
    }

    @Test
    void rejectedSpecAndItsReasonReachTheAgent() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.SPEC.replace("*(suposição 1)*", "*(suposição 1, correção)*"));

        var drafted = planner().draft(request(ENOUGH), UNKNOWN,
                new Planner.Correction("# Spec que a pessoa editou", "só administradores podem cadastrar"));

        assertThat(drafted.succeeded()).isTrue();
        AgentPort.Request sent = agent.requests().getLast();
        assertThat(sent.task()).contains("# Spec que a pessoa editou", "só administradores podem cadastrar");
        assertThat(sent.instructions()).contains("mudando só o que o motivo pede");
    }

    @Test
    void agentOnlyReadsAndNoCopyIsLeftOpen() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION);

        planner().ask(request(ENOUGH));

        AgentPort.Request sent = agent.requests().getFirst();
        assertThat(sent.tools()).containsExactly("Read", "Glob", "Grep");
        assertThat(sent.checks()).isNull();
        assertThat(sent.workspace()).doesNotExist();
        assertThat(trials).singleElement().satisfies(trial -> assertThat(trial.diff().isEmpty()).isTrue());
    }

    @Test
    void changedCopyIsAViolation() {
        agent.writes(Role.PLANNER, Map.of("App.java", "class App {}"), SpecSamples.QUESTION);

        var asked = planner().ask(request(ENOUGH));

        assertThat(asked.violation()).isTrue();
        assertThat(asked.failure()).contains("só pode ler", "App.java");
        assertThat(asked.value()).isNull();
    }

    @Test
    void answerOutsideTheFormatIsCorrectedOnceWithoutTools() {
        agent.writes(Role.PLANNER, Map.of(), "Pode repetir o nome?")
                .writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION);

        var asked = planner().ask(request(ENOUGH));

        assertThat(asked.value()).hasSize(1);
        assertThat(asked.cost().tokens()).isEqualTo(2 * 6_300);
        AgentPort.Request repair = agent.requests().getLast();
        assertThat(repair.tools()).isEmpty();
        assertThat(repair.task()).contains("Pode repetir o nome?", "Problemas:", "SEM PERGUNTAS");
    }

    @Test
    void specStillOutsideTheFormatIsAFailureWithTheText() {
        String wrong = SpecSamples.SPEC.replace("*(suposição 1)*", "");
        agent.writes(Role.PLANNER, Map.of(), wrong).writes(Role.PLANNER, Map.of(), wrong);

        var drafted = planner().draft(request(ENOUGH), UNKNOWN, null);

        assertThat(drafted.failure()).contains("R-01 não termina com a origem");
        assertThat(drafted.value().text()).isEqualTo(wrong);
        assertThat(drafted.records()).hasSize(2);
    }

    @Test
    void correctionDoesNotStartWithoutTokens() {
        agent.writes(Role.PLANNER, Map.of(), "Pode repetir o nome?");

        assertThat(planner().ask(request(6_300)).failure()).contains("SEM PERGUNTAS");
        assertThat(agent.requests()).hasSize(1);
    }

    @Test
    void unfinishedAgentIsAFailureWithItsReason() {
        agent.answers(Role.PLANNER, new AgentPort.Result(AgentPort.Outcome.USAGE_LIMIT, "", AgentPort.Usage.NONE,
                "modelo", "0.0.0", 1, Map.of(), "Limite de uso da conta atingido"));

        var asked = planner().ask(request(ENOUGH));

        assertThat(asked.failure()).isEqualTo("Limite de uso da conta atingido");
        assertThat(asked.violation()).isFalse();
        assertThat(trials).hasSize(1);
    }

    private static Planner.Request request(long tokensLeft) {
        return new Planner.Request(new RepoPort.Source(".", "inicio", null), "quero cadastrar categorias", "modelo",
                Duration.ofMinutes(10), tokensLeft);
    }

    private Planner planner() {
        var repo = new FakeRepo(temp).revision(".", "inicio", Map.of("AGENTS.md", "regras"));
        return new Planner(repo, agent, trial -> {
            trials.add(trial);
            return temp.resolve("registro-" + trials.size());
        }, Clock.systemUTC());
    }
}
