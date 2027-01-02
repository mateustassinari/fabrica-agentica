package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpecDraftTest {

    private static final List<Answer> ANSWERS = List.of(
            new Answer(new Question("Pode repetir o nome?", "não"), "pode"),
            new Answer(new Question("Qual o tamanho máximo?", "100 letras"), "não sei"));

    private static final String SPEC = """
            # Cadastrar categorias

            ## Objetivo

            Guardar categorias.

            ## Regras

            - **R-01** QUANDO receber um nome, O SISTEMA DEVE gravar a categoria. *(pedido, resposta 1)*
            - **R-02** SE o nome passar de 100 letras, ENTÃO O SISTEMA DEVE recusar (400). *(suposição 2)*
            - **R-03** O SISTEMA DEVE responder em JSON. *(projeto)*

            ## Exemplos

            | Nome | Resultado |
            | --- | --- |
            | A | 201 |

            ## Fora do escopo

            Apagar categorias.
            """;

    @Test
    void validSpecHasTheRulesAndTheirOrigins() {
        var reading = SpecDraft.read(SPEC, ANSWERS, false);

        assertThat(reading.problems()).isEmpty();
        SpecDraft draft = reading.value();
        assertThat(draft.text()).isEqualTo(SPEC);
        assertThat(draft.rules()).extracting(SpecDraft.Rule::id).containsExactly("R-01", "R-02", "R-03");
        assertThat(draft.rules().getFirst().origins()).containsExactly("pedido", "resposta 1");
        assertThat(draft.assumptions()).singleElement().satisfies(rule -> {
            assertThat(rule.id()).isEqualTo("R-02");
            assertThat(rule.text()).isEqualTo("SE o nome passar de 100 letras, ENTÃO O SISTEMA DEVE recusar (400).");
        });
    }

    @Test
    void assumptionOutsideTheRulesIsFound() {
        String spec = SPEC.replace("Apagar categorias.", "- Apagar categorias. *(suposição)*\n- Ordenar. *(pedido)*");

        assertThat(SpecDraft.read(spec, ANSWERS, false).value().otherAssumptions())
                .containsExactly("- Apagar categorias. *(suposição)*");
    }

    @Test
    void openingSentenceAndCodeFenceAreRemoved() {
        var reading = SpecDraft.read("Segue a spec:\n\n```markdown\n" + SPEC + "```\nAlgo mais?", ANSWERS, false);

        assertThat(reading.problems()).isEmpty();
        assertThat(reading.value().text()).isEqualTo(SPEC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Objetivo", "Regras", "Exemplos", "Fora do escopo"})
    void everySectionIsRequired(String section) {
        assertThat(SpecDraft.read(SPEC.replace("## " + section, "## Outra"), ANSWERS, false).problems())
                .contains("Seção \"## " + section + "\" ausente ou vazia");
    }

    /** Sem a origem, a pessoa não sabe que uma regra foi completada pelo Planner. */
    @Test
    void everyRuleNeedsAKnownOriginAtTheEnd() {
        assertThat(problems("*(projeto)*", "")).containsExactly("R-03 não termina com a origem, como *(pedido)*");
        assertThat(problems("*(projeto)*", "*()*")).containsExactly("R-03 não termina com a origem, como *(pedido)*");
        assertThat(problems("*(projeto)*", "*(bom senso)*")).containsExactly("Origem desconhecida: bom senso");
        assertThat(problems("DEVE responder em JSON. *(projeto)*", "DEVE *(projeto)* responder em JSON."))
                .containsExactly("R-03 não termina com a origem, como *(pedido)*");
    }

    /** O que a pessoa não respondeu não pode aparecer como decisão dela. */
    @Test
    void assumptionIsNeverShownAsAnAnswer() {
        assertThat(problems("*(suposição 2)*", "*(resposta 2)*"))
                .containsExactly("A origem \"resposta 2\" deveria ser \"suposição 2\": a pessoa não soube responder",
                        "Nada na spec cita \"suposição 2\": a pergunta 2 ficou de fora");
    }

    /** "Maiúsculas não importam; acentos, não sei": uma parte é resposta, e a outra, suposição. */
    @Test
    void halfAnsweredQuestionMayHaveBothOrigins() {
        assertThat(problems("*(projeto)*", "*(suposição 1)*")).isEmpty();
        assertThat(problems("pedido, resposta 1", "pedido, suposição 1")).isEmpty();
    }

    @Test
    void noAnswerIsLeftOut() {
        assertThat(problems("pedido, resposta 1", "pedido"))
                .containsExactly("Nada na spec cita \"resposta 1\": a pergunta 1 ficou de fora");
        assertThat(problems("pedido, resposta 1", "pedido, resposta 1, resposta 3"))
                .containsExactly("A origem \"resposta 3\" cita uma pergunta que não existe");
    }

    /** O que a pessoa pediu ao recusar tem origem própria, que não existe antes de uma recusa. */
    @Test
    void correctionIsAnOriginOnlyAfterARejection() {
        String spec = SPEC.replace("*(projeto)*", "*(correção)*");

        assertThat(SpecDraft.read(spec, ANSWERS, true).problems()).isEmpty();
        assertThat(SpecDraft.read(spec, ANSWERS, false).problems())
                .containsExactly("A origem \"correção\" só existe depois de uma recusa");
    }

    /** "Não precisa apagar" é uma resposta que vira limite, e não regra. */
    @Test
    void answerMayBeCitedOutsideTheScope() {
        String spec = SPEC.replace("pedido, resposta 1", "pedido")
                .replace("Apagar categorias.", "Apagar categorias. *(resposta 1)*");

        assertThat(SpecDraft.read(spec, ANSWERS, false).problems()).isEmpty();
    }

    @Test
    void ruleOutsideTheFormatIsNotIgnored() {
        assertThat(problems("- **R-03**", "- R-03")).singleElement().asString().startsWith("Regra fora do formato");
        assertThat(problems("**R-03**", "**R-01**")).containsExactly("R-01 aparece mais de uma vez");
    }

    @Test
    void textWithoutASpecIsNotADraft() {
        assertThat(SpecDraft.read("Não consegui.", List.of(), false).problems())
                .contains("Falta o título, em uma linha que começa com \"# \"");
    }

    private static List<String> problems(String from, String to) {
        return SpecDraft.read(SPEC.replace(from, to), ANSWERS, false).problems();
    }
}
