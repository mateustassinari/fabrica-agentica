package br.com.fabrica.fake;

/** Respostas do Planner no formato combinado, para os testes. */
public final class SpecSamples {

    public static final String QUESTION = "PERGUNTA: Pode repetir o nome?\nSUGESTÃO: não";

    public static final String TWO_QUESTIONS = QUESTION + "\nPERGUNTA: Qual o tamanho máximo?\nSUGESTÃO: 100 letras";

    /** A spec de quem não soube responder à {@link #QUESTION}. */
    public static final String SPEC = """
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

    private SpecSamples() {
    }
}
