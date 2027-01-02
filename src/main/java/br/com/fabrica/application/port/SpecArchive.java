package br.com.fabrica.application.port;

import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.RunId;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Os arquivos que a pessoa lê e edita. Cada versão da spec é um arquivo novo: a que ela editou nunca é
 * sobrescrita.
 */
public interface SpecArchive {

    /** O pedido e as respostas, para consultar depois. */
    Path saveInterview(RunId id, String request, List<Answer> answers);

    Path saveSpec(RunId id, String text);

    /** Um rascunho fora do formato, com outro nome para não ser usado por engano. */
    Path saveDraft(RunId id, String text);

    /** A última versão da spec, como está agora no arquivo. */
    Optional<Saved> latest(RunId id);

    record Saved(Path file, String text) {
    }

    /**
     * Reserva a execução para este comando.
     *
     * @throws IllegalStateException se outro comando estiver com ela
     */
    Lock lock(RunId id);

    /** Uma execução reservada. */
    interface Lock extends AutoCloseable {

        @Override
        void close();
    }
}
