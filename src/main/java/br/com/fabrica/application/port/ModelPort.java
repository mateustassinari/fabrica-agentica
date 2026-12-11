package br.com.fabrica.application.port;

import br.com.fabrica.domain.Role;

/** Acesso ao modelo de linguagem. Só o adaptador desta porta conhece o SDK (constituição, F2). */
public interface ModelPort {

    Reply call(Request request);

    /**
     * O que um papel pede ao modelo.
     *
     * @param instructions regras do papel, escritas pela fábrica
     * @param input conteúdo da tarefa; inclui texto não confiável, como saída de ferramentas
     */
    record Request(Role role, String instructions, String input, int maxOutputTokens) {
    }

    /** A resposta e quanto ela custou, para o controle de orçamento. */
    record Reply(String text, Usage usage) {
    }

    record Usage(long inputTokens, long outputTokens) {

        public long total() {
            return Math.addExact(inputTokens, outputTokens);
        }
    }
}
