package br.com.fabrica.application.port;

import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.util.List;

/** O repositório alvo. Não existe operação de merge, de propósito (constituição, F10). */
public interface RepoPort {

    /** Cria uma pasta de trabalho nova com o repositório na revisão pedida. */
    Path checkout(String repository, String revision);

    /** O que mudou na pasta de trabalho desde o {@link #checkout}. */
    Diff diff(Path workspace);

    /**
     * Uma mudança no alvo.
     *
     * @param changedFiles arquivos criados, alterados ou apagados, em ordem
     * @param patch a mudança em texto
     */
    record Diff(List<WorkspacePath> changedFiles, String patch) {

        public Diff {
            changedFiles = List.copyOf(changedFiles);
        }

        public boolean isEmpty() {
            return changedFiles.isEmpty();
        }

        /** Identifica o artefato: a verificação verde vale para este hash e nenhum outro. */
        public ContentHash hash() {
            return ContentHash.of(patch);
        }
    }
}
