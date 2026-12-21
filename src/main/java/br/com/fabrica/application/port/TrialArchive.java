package br.com.fabrica.application.port;

import br.com.fabrica.application.Trial;
import java.nio.file.Path;

/** Guarda o registro de uma tentativa, para conferir depois o que o agente fez e quanto custou. */
public interface TrialArchive {

    /** Devolve onde o registro ficou. */
    Path save(Trial trial);
}
