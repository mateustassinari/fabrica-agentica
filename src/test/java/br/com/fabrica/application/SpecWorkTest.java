package br.com.fabrica.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import br.com.fabrica.adapter.archive.FileSpecArchive;
import br.com.fabrica.adapter.state.SqliteState;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.SpecRequests;
import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.Question;
import br.com.fabrica.domain.Role;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunId;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import br.com.fabrica.fake.SpecSamples;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Cada passo abre o banco de novo, como faz um comando: nada pode depender da memória do anterior. */
class SpecWorkTest {

    private static final Question QUESTION = new Question("Pode repetir o nome?", "não");

    @TempDir
    private Path temp;

    private final FakeAgent agent = new FakeAgent();

    @Test
    void requestBecomesAnApprovedSpecOneCommandAtATime() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION).writes(Role.PLANNER, Map.of(), SpecSamples.SPEC);
        RunId id = start(600_000);

        assertThat(work().step(id).run().state()).isEqualTo(RunState.AWAITING_ANSWERS);
        work().answer(id, 1, new Answer(QUESTION, ""));
        assertThat(work().finishAnswers(id).state()).isEqualTo(RunState.SPECIFYING);
        assertThat(work().step(id).run().state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);
        Run approved = work().approve(id, "pessoa");

        assertThat(approved.state()).isEqualTo(RunState.PLANNING);
        assertThat(approved.progress().specApproved()).isTrue();
        assertThat(approved.progress().spent().tokens()).isEqualTo(2 * 6_300);
        assertThat(work().tokensLeft(id)).isEqualTo(600_000 - 2 * 6_300);
        assertThat(work().spec(id).text()).isEqualTo(SpecSamples.SPEC);
        assertThat(work().spec(id).file().resolveSibling("interview.md")).content().contains("não soube responder");
    }

    @Test
    void answersGivenBeforeStoppingAreKept() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.TWO_QUESTIONS);
        RunId id = start(600_000);
        work().step(id);

        work().answer(id, 1, new Answer(QUESTION, "pode"));

        assertThat(work().interview(id)).satisfiesExactly(
                first -> assertThat(first.answer()).isEqualTo(new Answer(QUESTION, "pode")),
                second -> assertThat(second.answer()).isNull());
        assertThatIllegalStateException().isThrownBy(() -> work().finishAnswers(id))
                .withMessageContaining("Qual o tamanho máximo?");
    }

    /** "Não sei" é uma resposta: a pergunta não volta. */
    @Test
    void notKnowingIsDifferentFromNotAnswering() {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION);
        RunId id = start(600_000);
        work().step(id);

        work().answer(id, 1, new Answer(QUESTION, "não sei"));

        assertThat(work().interview(id)).singleElement()
                .satisfies(item -> assertThat(item.answer()).isNotNull().returns(false, Answer::known));
    }

    @Test
    void interruptedStepIsDoneAgain() {
        agent.answers(Role.PLANNER, new AgentPort.Result(AgentPort.Outcome.USAGE_LIMIT, "", AgentPort.Usage.NONE,
                "modelo", "0.0.0", 1, Map.of(), "Limite de uso da conta atingido"))
                .writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION);
        RunId id = start(600_000);

        SpecWork.Step first = work().step(id);

        assertThat(first.failure()).contains("Limite de uso");
        assertThat(first.run().state()).isEqualTo(RunState.ASKING);
        assertThat(work().step(id).run().state()).isEqualTo(RunState.AWAITING_ANSWERS);
    }

    @Test
    void approvalIsForTheTextThePersonEdited() throws IOException {
        RunId id = awaitingApproval(600_000);
        Files.writeString(work().spec(id).file(), SpecSamples.SPEC.replace("409", "422"));

        Run approved = work().approve(id, "pessoa");

        assertThat(approved.progress().specApproved()).isTrue();
        assertThat(SqliteState.open(file()).events(id)).extracting("reason")
                .contains("spec alterada pela pessoa", "spec aprovada por pessoa");
    }

    /** Constituição, F8: a aprovação não cobre o que mudou depois dela. */
    @Test
    void editAfterTheApprovalNeedsANewOne() throws IOException {
        RunId id = awaitingApproval(600_000);
        work().approve(id, "pessoa");
        assertThat(work().noticeEdits(id).state()).isEqualTo(RunState.PLANNING);

        Files.writeString(work().spec(id).file(), SpecSamples.SPEC + "mais uma linha\n");

        Run run = work().noticeEdits(id);
        assertThat(run.state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);
        assertThat(run.progress().specApproved()).isFalse();
    }

    /** O Planner recebe o texto editado, e o arquivo da pessoa continua lá. */
    @Test
    void rejectedSpecIsRewrittenFromTheEditedText() throws IOException {
        RunId id = awaitingApproval(600_000);
        Path first = work().spec(id).file();
        Files.writeString(first, SpecSamples.SPEC.replace("Apagar.", "Apagar e editar."));
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.SPEC.replace("suposição 1", "suposição 1, correção"));

        assertThat(work().reject(id, "responder 422").state()).isEqualTo(RunState.SPECIFYING);
        work().step(id);

        assertThat(agent.requests().getLast().task()).contains("Apagar e editar.", "responder 422");
        assertThat(work().spec(id).file()).hasFileName("spec-2.md");
        assertThat(first).content().contains("Apagar e editar.");
        assertThat(work().formatProblems(id)).isEmpty();
    }

    @Test
    void specOutsideTheFormatIsKeptApartAndCosts() {
        agent.writes(Role.PLANNER, Map.of(), "SEM PERGUNTAS").writes(Role.PLANNER, Map.of(), "Não consegui.")
                .writes(Role.PLANNER, Map.of(), "Não consegui.");
        RunId id = start(600_000);
        work().step(id);

        SpecWork.Step step = work().step(id);

        assertThat(step.failure()).contains("Falta o título");
        assertThat(step.draft()).singleElement().satisfies(file -> assertThat(file).hasFileName("draft.md"));
        assertThat(step.run().state()).isEqualTo(RunState.SPECIFYING);
        assertThat(step.run().progress().spent().tokens()).isEqualTo(3 * 6_300);
    }

    @Test
    void rewriteDoesNotStartWithoutTokens() {
        RunId id = awaitingApproval(2 * 6_300);

        assertThat(work().tokensLeft(id)).isZero();
        assertThat(work().reject(id, "outra coisa").state()).isEqualTo(RunState.ABORTED);
        assertThat(agent.requests()).hasSize(2);
    }

    @Test
    void plannerThatWritesEndsTheRun() {
        agent.writes(Role.PLANNER, Map.of("App.java", "class App {}"), SpecSamples.QUESTION);
        RunId id = start(600_000);

        assertThat(work().step(id).run().state()).isEqualTo(RunState.VIOLATION);
    }

    private RunId awaitingApproval(long maxTokens) {
        agent.writes(Role.PLANNER, Map.of(), SpecSamples.QUESTION).writes(Role.PLANNER, Map.of(), SpecSamples.SPEC);
        RunId id = start(maxTokens);
        work().step(id);
        work().answer(id, 1, new Answer(QUESTION, ""));
        work().finishAnswers(id);
        work().step(id);
        return id;
    }

    private RunId start(long maxTokens) {
        return work().start("quero cadastrar categorias", new SpecRequests.Order(
                new RepoPort.Source(".", "inicio", null), "modelo", Duration.ofMinutes(10), maxTokens)).id();
    }

    private Path file() {
        return temp.resolve("fabrica.db");
    }

    private SpecWork work() {
        var repo = new FakeRepo(temp).revision(".", "inicio", Map.of("AGENTS.md", "regras"));
        var state = SqliteState.open(file());
        return new SpecWork(state, state.specRequests(), new FileSpecArchive(temp.resolve("specs")),
                new Planner(repo, agent, trial -> temp.resolve("registro"), Clock.systemUTC()), repo,
                Clock.systemUTC());
    }
}
