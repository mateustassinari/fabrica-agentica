package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.adapter.archive.FileSpecArchive;
import br.com.fabrica.adapter.state.SqliteState;
import br.com.fabrica.application.Planner;
import br.com.fabrica.application.SpecWork;
import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.domain.Role;
import br.com.fabrica.domain.Run;
import br.com.fabrica.domain.RunState;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import br.com.fabrica.fake.SpecSamples;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import picocli.CommandLine;

/** A conversa inteira, com cada comando abrindo o banco de novo: {@code spec}, {@code resume} e {@code runs}. */
class SpecCommandTest {

    private static final String SPEC = SpecSamples.SPEC.replace("*(suposição 1)*",
            "*(resposta 1)*\n- **R-02** SE o nome passar de 100 letras, ENTÃO O SISTEMA DEVE recusar. *(suposição 2)*")
            .replace("Apagar.", "Apagar. *(suposição)*");

    @TempDir
    private Path temp;

    private final StringWriter output = new StringWriter();
    private final FakeAgent agent = new FakeAgent();

    @BeforeEach
    void writeConfiguration() throws IOException {
        Files.writeString(temp.resolve("protegidos.txt"), "AGENTS.md\n");
        Files.writeString(temp.resolve("alvo.properties"), """
                protected-paths=protegidos.txt
                before-finish=./gradlew test
                commands=./gradlew test
                verify=./gradlew build
                tests=**/src/test/**
                """);
    }

    /** Enter sem texto é "não sei": a regra aparece na lista de suposições. */
    @Test
    void answersAndApprovalInOneGo() {
        plannerWrites(SpecSamples.TWO_QUESTIONS, "SEM PERGUNTAS", SPEC);

        assertThat(spec("pode, sim\n\ns\n")).isZero();

        assertThat(output.toString()).contains("1. Pode repetir o nome?", "Sugestão: 100 letras",
                "# Categorias", "2 regras, 1 com suposição", "R-02 SE o nome passar", "(suposição 2)",
                "E fora das regras:", "  Apagar.", "Spec aprovada:", "spec.md");
        assertThat(agent.requests().getLast().task()).contains("Resposta: pode, sim", "Cite como: suposição 2");
        assertThat(onlyRun().state()).isEqualTo(RunState.PLANNING);
    }

    /** Sair no meio das perguntas não perde as respostas nem gasta tokens de novo. */
    @Test
    void resumeAsksOnlyWhatIsMissing() {
        plannerWrites(SpecSamples.TWO_QUESTIONS, "SEM PERGUNTAS", SPEC);

        assertThat(spec("pode\n")).isEqualTo(3);
        assertThat(output.toString()).contains("Para continuar: fabrica resume "
                + onlyRun().id().toString().substring(0, 8));
        output.getBuffer().setLength(0);

        assertThat(resume("\ns\n")).isZero();
        assertThat(output.toString()).contains("Falta responder 1 de 2", "2. Qual o tamanho máximo?")
                .doesNotContain("1. Pode repetir");
        assertThat(agent.requests()).hasSize(3);
    }

    /** Quem usa decide quando basta: o que faltou vira suposição, sem outra rodada. */
    @Test
    void personCanStopTheQuestions() {
        plannerWrites(SpecSamples.TWO_QUESTIONS, SPEC.replace("resposta 1", "suposição 1"));

        assertThat(spec("/fim\ns\n")).isZero();

        assertThat(output.toString()).contains("digite /fim", "2 pergunta(s) sem resposta").doesNotContain("2. Qual");
        assertThat(agent.requests()).hasSize(2);
        assertThat(agent.requests().getLast().task()).contains("Cite como: suposição 1", "Cite como: suposição 2");
    }

    @Test
    void personCanAskForMoreQuestions() {
        plannerWrites(SpecSamples.QUESTION, SpecSamples.QUESTION, SpecSamples.QUESTION, "SEM PERGUNTAS",
                SpecSamples.SPEC.replace("*(suposição 1)*", "*(resposta 1, resposta 2, resposta 3)*"));

        assertThat(spec("a\nb\n/talvez\n/mais\nc\n/mais\ns\n")).isZero();

        assertThat(output.toString()).contains("/mais para mais perguntas", "Não entendi: /talvez",
                "Procurando mais dúvidas...", "Mais 1 pergunta(s)",
                "3. Pode repetir o nome?", "Nenhuma dúvida a mais.");
        assertThat(agent.requests()).hasSize(5);
    }

    /** Uma resposta que só começa com barra, como um endereço, continua sendo resposta. */
    @Test
    void slashAloneIsNotACommand() {
        plannerWrites(SpecSamples.QUESTION, "SEM PERGUNTAS", SpecSamples.SPEC.replace("suposição 1", "resposta 1"));

        assertThat(spec("/categorias\ns\n")).isZero();
        assertThat(agent.requests().getLast().task()).contains("Resposta: /categorias");
    }

    @Test
    void approvalCanWaitForAnotherDay() {
        plannerWrites("SEM PERGUNTAS", SPEC.replace("resposta 1", "pedido").replace("suposição 2", "projeto"));

        assertThat(spec("\n")).isEqualTo(3);
        assertThat(onlyRun().state()).isEqualTo(RunState.AWAITING_SPEC_APPROVAL);

        assertThat(resume("s\n")).isZero();
        assertThat(agent.requests()).hasSize(2);
    }

    @Test
    void rejectedSpecComesBackRewritten() {
        plannerWrites("SEM PERGUNTAS", SpecSamples.SPEC.replace("suposição 1", "pedido"),
                SpecSamples.SPEC.replace("recusar nome repetido", "aceitar nome repetido").replace("suposição 1", "correção"));

        assertThat(spec("n\n\nn\npode repetir o nome\ns\n")).isZero();

        assertThat(output.toString()).contains("A spec não foi recusada", "aceitar nome repetido", "spec-2.md");
        assertThat(agent.requests().getLast().task()).contains("pode repetir o nome");
    }

    @Test
    void failedStepSaysHowToTryAgain() {
        plannerWrites("SEM PERGUNTAS", "Não consegui.", "Não consegui.");

        assertThat(spec("")).isEqualTo(1);

        assertThat(output.toString()).contains("Não deu certo: Falta o título", "draft.md", "Registro:",
                "Nada se perdeu. Para tentar de novo: fabrica resume");
    }

    @Test
    void runsListsWhatEachOneWaitsFor() {
        assertThat(execute(new RunsCommand(beans().getBeanProvider(StatePort.class)))).isZero();
        assertThat(output.toString()).contains("Nenhuma execução em andamento");
        plannerWrites(SpecSamples.QUESTION, SpecSamples.QUESTION);
        spec("");
        spec("");
        output.getBuffer().setLength(0);

        execute(new RunsCommand(beans().getBeanProvider(StatePort.class)));
        assertThat(output.toString()).contains("2 execução(ões)", "esperando as suas respostas",
                "\"quero cadastrar categorias\"");

        assertThat(resume("")).isEqualTo(1);
        assertThat(output.toString()).contains("Mais de uma execução serve");
    }

    @Test
    void resumeWithoutAnythingOpen() {
        assertThat(resume("")).isEqualTo(1);
        assertThat(output.toString()).contains("Nenhuma execução em aberto");
    }

    private void plannerWrites(String... answers) {
        for (String answer : answers) {
            agent.writes(Role.PLANNER, Map.of(), answer);
        }
    }

    private Run onlyRun() {
        return SqliteState.open(temp.resolve("fabrica.db")).all().getFirst();
    }

    private int spec(String typed) {
        return execute(new SpecCommand(beans().getBeanProvider(SpecWork.class), new StringReader(typed)),
                "--target", temp.resolve("alvo.properties").toString(), "--repo", "alvo", "--revision", "inicio",
                "quero cadastrar categorias");
    }

    private int resume(String typed) {
        var beans = beans();
        return execute(new ResumeCommand(beans.getBeanProvider(SpecWork.class),
                beans.getBeanProvider(StatePort.class), new StringReader(typed)));
    }

    private int execute(Callable<Integer> command, String... args) {
        return new CommandLine(command).setOut(new PrintWriter(output, true)).execute(args);
    }

    private StaticListableBeanFactory beans() {
        var repo = new FakeRepo(temp).revision("alvo", "inicio", Map.of("AGENTS.md", "regras"));
        var state = SqliteState.open(temp.resolve("fabrica.db"));
        var planner = new Planner(repo, agent, trial -> temp.resolve("registro"), Clock.systemUTC());
        return new StaticListableBeanFactory(Map.of("state", state, "work", new SpecWork(state, state.specRequests(),
                new FileSpecArchive(temp.resolve("specs")), planner, repo, Clock.systemUTC())));
    }
}
