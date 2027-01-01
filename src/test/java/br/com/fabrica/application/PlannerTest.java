package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import br.com.fabrica.adapter.archive.FileSpecArchive;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlannerTest {

    private static final String QUESTIONS = "PERGUNTA: Pode repetir o nome?\nSUGESTÃO: não";
    private static final String SPEC = """
            # Categorias

            ## Objetivo

            Guardar categorias.

            ## Regras

            - **R-01** O SISTEMA DEVE recusar nome repetido. *(suposição 1)*

            ## Exemplos

            A, A: 409

            ## Fora do escopo

            Apagar.
            """;

    @TempDir
    private Path temp;

    private final FakeAgent agent = new FakeAgent();
    private final List<Trial> trials = new ArrayList<>();

    @Test
    void requestBecomesQuestionsAndThenASpec() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS).writes(Role.PLANNER, Map.of(), SPEC);

        Planner.Asked asked = planner().ask(request(300_000));
        Planner.Drafted drafted = planner().draft(request(300_000), asked, unknown(asked));

        assertThat(asked.questions()).containsExactly(new Question("Pode repetir o nome?", "não"));
        assertThat(drafted.failure()).isEmpty();
        assertThat(drafted.file()).hasFileName("spec.md").hasContent(SPEC.strip());
        assertThat(drafted.file().resolveSibling("interview.md")).content().contains("quero cadastrar categorias");
        assertThat(drafted.cost().tokens()).isEqualTo(2 * 6_300);
        assertThat(drafted.records()).hasSize(2);
    }

    /** Quem escreve a spec precisa saber o que a pessoa não respondeu. */
    @Test
    void unansweredQuestionReachesTheAgentAsAnAssumption() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS).writes(Role.PLANNER, Map.of(), SPEC);

        Planner.Asked asked = planner().ask(request(300_000));
        planner().draft(request(300_000), asked, unknown(asked));

        assertThat(agent.requests().getLast().task()).contains("quero cadastrar categorias", "Pode repetir o nome?",
                "Sugestão: não", "não soube responder", "Cite como: suposição 1");
    }

    @Test
    void agentOnlyReadsAndNoCopyIsLeftOpen() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS);

        planner().ask(request(300_000));

        AgentPort.Request sent = agent.requests().getFirst();
        assertThat(sent.tools()).containsExactly("Read", "Glob", "Grep");
        assertThat(sent.checks()).isNull();
        assertThat(sent.workspace()).doesNotExist();
        assertThat(trials).singleElement().satisfies(trial -> assertThat(trial.diff().isEmpty()).isTrue());
    }

    @Test
    void changedCopyIsAFailure() {
        agent.writes(Role.PLANNER, Map.of("App.java", "class App {}"), QUESTIONS);

        Planner.Asked asked = planner().ask(request(300_000));

        assertThat(asked.failure()).contains("só pode ler", "App.java");
        assertThat(asked.questions()).isEmpty();
    }

    @Test
    void answerOutsideTheFormatIsCorrectedOnceWithoutTools() {
        agent.writes(Role.PLANNER, Map.of(), "Pode repetir o nome?").writes(Role.PLANNER, Map.of(), QUESTIONS);

        Planner.Asked asked = planner().ask(request(300_000));

        assertThat(asked.questions()).hasSize(1);
        assertThat(asked.cost().tokens()).isEqualTo(2 * 6_300);
        AgentPort.Request repair = agent.requests().getLast();
        assertThat(repair.tools()).isEmpty();
        assertThat(repair.task()).contains("Pode repetir o nome?", "Problemas:", "SEM PERGUNTAS");
    }

    @Test
    void specStillOutsideTheFormatIsKeptApart() {
        String wrong = SPEC.replace("*(suposição 1)*", "");
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS).writes(Role.PLANNER, Map.of(), wrong)
                .writes(Role.PLANNER, Map.of(), wrong);

        Planner.Asked asked = planner().ask(request(300_000));
        Planner.Drafted drafted = planner().draft(request(300_000), asked, unknown(asked));

        assertThat(drafted.failure()).contains("R-01 não termina com a origem");
        assertThat(drafted.file()).hasFileName("draft.md");
        assertThat(drafted.records()).hasSize(3);
    }

    /** O gasto das perguntas conta, e as respostas da pessoa não se perdem. */
    @Test
    void draftDoesNotStartWithoutTokens() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS);

        Planner.Asked asked = planner().ask(request(6_300));
        Planner.Drafted drafted = planner().draft(request(6_300), asked, unknown(asked));

        assertThat(drafted.failure()).contains("tokens esgotados", "6300 de 6300");
        assertThat(drafted.draft()).isNull();
        assertThat(agent.requests()).hasSize(1);
        assertThat(temp.resolve("specs").resolve(asked.id().toString()).resolve("interview.md")).exists();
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

        assertThat(planner().ask(request(300_000)).failure()).isEqualTo("Limite de uso da conta atingido");
        assertThat(trials).hasSize(1);
    }

    @Test
    void answersMustBelongToTheQuestions() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS);
        Planner.Asked asked = planner().ask(request(300_000));

        assertThatIllegalArgumentException().isThrownBy(() -> planner().draft(request(300_000), asked, List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> planner().draft(request(300_000), asked,
                List.of(new Answer(new Question("Outra?", "sim"), "sim"))));
    }

    private static List<Answer> unknown(Planner.Asked asked) {
        return asked.questions().stream().map(question -> new Answer(question, "não sei")).toList();
    }

    private static Planner.Request request(long maxTokens) {
        return new Planner.Request(new RepoPort.Source(".", "inicio", null), "quero cadastrar categorias", "modelo",
                Duration.ofMinutes(10), maxTokens);
    }

    private Planner planner() {
        var repo = new FakeRepo(temp).revision(".", "inicio", Map.of("AGENTS.md", "regras"));
        return new Planner(repo, agent, trial -> {
            trials.add(trial);
            return temp.resolve("registro-" + trials.size());
        }, new FileSpecArchive(temp.resolve("specs")), Clock.systemUTC());
    }
}
