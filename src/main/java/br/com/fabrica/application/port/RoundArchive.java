package br.com.fabrica.application.port;

import br.com.fabrica.application.Attempt;
import java.util.List;

/** Guarda as rodadas, uma tentativa de cada vez, para continuar de onde parou. */
public interface RoundArchive {

    /**
     * Abre a rodada com esta configuração, nova ou já começada. Só uma rodada fica aberta por vez.
     *
     * @throws IllegalStateException se outra rodada estiver em andamento nesta máquina
     */
    Journal open(Settings settings);

    /** Todas as rodadas guardadas. */
    List<Saved> list();

    /**
     * O que identifica uma rodada.
     *
     * @param id muda quando qualquer parte da configuração muda
     * @param commit commit exato de onde cada tentativa parte
     * @param hiddenCases quantos testes escondidos a tarefa tem
     */
    record Settings(String id, String task, String model, String commit, int hiddenCases) {
    }

    record Saved(Settings settings, List<Attempt> attempts) {

        public Saved {
            attempts = List.copyOf(attempts);
        }
    }

    /** O diário de uma rodada aberta. Nada do que foi escrito é alterado depois. */
    interface Journal extends AutoCloseable {

        /** As tentativas até aqui. A que começou e não terminou aparece como interrompida. */
        List<Attempt> attempts();

        void started(int number);

        /**
         * Anota a tentativa terminada.
         *
         * @param hiddenLog saída dos testes escondidos; vazia se não rodaram
         */
        void finished(Attempt attempt, String hiddenLog);

        @Override
        void close();
    }
}
