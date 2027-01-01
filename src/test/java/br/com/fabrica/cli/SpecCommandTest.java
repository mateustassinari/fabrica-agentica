package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.adapter.archive.FileSpecArchive;
import br.com.fabrica.application.Planner;
import br.com.fabrica.domain.Role;
import br.com.fabrica.fake.FakeAgent;
import br.com.fabrica.fake.FakeRepo;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import picocli.CommandLine;

class SpecCommandTest {

    private static final String QUESTIONS = """
            PERGUNTA: Pode repetir o nome?
            SUGESTÃO: não
            PERGUNTA: Qual o tamanho máximo?
            SUGESTÃO: 100 letras
            """;
    private static final String SPEC = """
            # Categorias

            ## Objetivo

            Guardar categorias.

            ## Regras

            - **R-01** O SISTEMA DEVE aceitar nome repetido. *(resposta 1)*
            - **R-02** SE o nome passar de 100 letras, ENTÃO O SISTEMA DEVE responder 400. *(suposição 2)*

            ## Exemplos

            A, A: 201

            ## Fora do escopo

            Apagar. *(suposição)*
            """;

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
    void answersFromTheTerminalBecomeASpec() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS).writes(Role.PLANNER, Map.of(), SPEC);

        assertThat(execute("pode, sim\n\n")).isZero();

        assertThat(output.toString()).contains("1. Pode repetir o nome?", "Sugestão: 100 letras",
                "2 regras, 1 com suposição", "R-02 SE o nome passar", "(suposição 2)", "E fora das regras:",
                "  Apagar.", "spec.md");
        assertThat(agent.requests().getLast().task()).contains("Resposta: pode, sim", "Cite como: suposição 2");
    }

    @Test
    void requestWithoutQuestionsGoesStraightToTheSpec() {
        agent.writes(Role.PLANNER, Map.of(), "SEM PERGUNTAS").writes(Role.PLANNER, Map.of(),
                SPEC.replace("resposta 1", "pedido").replace("suposição 2", "projeto"));

        assertThat(execute("")).isZero();

        assertThat(output.toString()).contains("Nenhuma pergunta", "2 regras, 0 com suposição");
    }

    /** Uma entrada que acabou não é o mesmo que "não sei": nenhum rascunho é pago à toa. */
    @Test
    void inputThatEndsEarlyStopsBeforeTheDraft() {
        agent.writes(Role.PLANNER, Map.of(), QUESTIONS);

        assertThat(execute("pode\n")).isEqualTo(1);

        assertThat(output.toString()).contains("terminou antes da resposta 2");
        assertThat(agent.requests()).hasSize(1);
    }

    @Test
    void specOutsideTheFormatExitsWithOne() {
        agent.writes(Role.PLANNER, Map.of(), "SEM PERGUNTAS").writes(Role.PLANNER, Map.of(), "Não consegui.")
                .writes(Role.PLANNER, Map.of(), "Não consegui.");

        assertThat(execute("")).isEqualTo(1);

        assertThat(output.toString()).contains("A spec não ficou pronta", "Falta o título", "draft.md", "Registro:");
    }

    private int execute(String typed) {
        var repo = new FakeRepo(temp).revision(".", "inicio", Map.of("AGENTS.md", "regras"));
        var planner = new Planner(repo, agent, trial -> temp.resolve("registro"),
                new FileSpecArchive(temp.resolve("specs")), Clock.systemUTC());
        var beans = new StaticListableBeanFactory(Map.of("planner", planner));
        return new CommandLine(new SpecCommand(beans.getBeanProvider(Planner.class), new StringReader(typed)))
                .setOut(new PrintWriter(output))
                .execute("--target", temp.resolve("alvo.properties").toString(), "--revision", "inicio",
                        "quero cadastrar categorias");
    }
}
