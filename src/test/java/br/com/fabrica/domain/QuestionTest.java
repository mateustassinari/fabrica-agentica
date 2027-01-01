package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QuestionTest {

    @Test
    void questionsAreReadInPairsAndOtherLinesAreIgnored() {
        var reading = Question.read("""
                Li o projeto. Minhas dúvidas:

                PERGUNTA: Pode repetir o nome?
                SUGESTÃO: não
                PERGUNTA: Qual o tamanho máximo?
                  SUGESTÃO: 100 letras
                """, 5);

        assertThat(reading.problems()).isEmpty();
        assertThat(reading.value()).containsExactly(new Question("Pode repetir o nome?", "não"),
                new Question("Qual o tamanho máximo?", "100 letras"));
    }

    @Test
    void noQuestionsIsAValidAnswer() {
        var reading = Question.read("SEM PERGUNTAS\n", 5);

        assertThat(reading.valid()).isTrue();
        assertThat(reading.value()).isEmpty();
    }

    /** Uma resposta que não se entende não pode virar "nenhuma dúvida". */
    @Test
    void answerOutsideTheFormatIsAProblem() {
        assertThat(Question.read("1. Pode repetir o nome?", 5).problems()).singleElement().asString()
                .contains("PERGUNTA:", "SEM PERGUNTAS");
        assertThat(Question.read("", 5).valid()).isFalse();
    }

    @Test
    void everyQuestionNeedsASuggestion() {
        assertThat(Question.read("PERGUNTA: a?\nPERGUNTA: b?\nSUGESTÃO: sim", 5).problems()).singleElement()
                .asString().contains("\"a?\"");
        assertThat(Question.read("PERGUNTA: a?", 5).valid()).isFalse();
        assertThat(Question.read("PERGUNTA: a?\nSUGESTÃO:", 5).valid()).isFalse();
    }

    @Test
    void moreQuestionsThanAllowedIsAProblem() {
        String two = "PERGUNTA: a?\nSUGESTÃO: sim\n".repeat(2);

        assertThat(Question.read(two, 2).valid()).isTrue();
        assertThat(Question.read(two, 1).problems()).containsExactly("São 2 perguntas, e o máximo é 1");
    }
}
