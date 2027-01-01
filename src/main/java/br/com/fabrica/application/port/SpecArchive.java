package br.com.fabrica.application.port;

import br.com.fabrica.domain.Answer;
import br.com.fabrica.domain.RunId;
import java.nio.file.Path;
import java.util.List;

/** Guarda o pedido, as respostas da pessoa e a spec. Nada que já foi guardado é sobrescrito. */
public interface SpecArchive {

    /** O pedido e as respostas. Guardados antes do rascunho: se ele falhar, a pessoa não perde o que escreveu. */
    Path saveInterview(RunId id, String request, List<Answer> answers);

    /**
     * O rascunho da spec.
     *
     * @param valid um rascunho fora do formato fica com outro nome, para não ser usado por engano
     */
    Path saveDraft(RunId id, String text, boolean valid);
}
