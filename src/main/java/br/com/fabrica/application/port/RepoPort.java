package br.com.fabrica.application.port;

import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** O repositório alvo. Não existe operação de merge, de propósito (constituição, F10). */
public interface RepoPort {

    /**
     * Cria uma pasta de trabalho nova com o conteúdo pedido, sem o histórico do repositório (ADR 4).
     * Duas cópias da mesma origem começam iguais.
     */
    Path checkout(Source source);

    /** Cópia do repositório inteiro na revisão pedida. */
    default Path checkout(String repository, String revision) {
        return checkout(new Source(repository, revision, null));
    }

    /**
     * De onde vem a pasta de trabalho.
     *
     * @param repository repositório de origem
     * @param revision tag, branch ou commit
     * @param directory só esta pasta do repositório vira a pasta de trabalho; {@code null} para tudo
     */
    record Source(String repository, String revision, @Nullable WorkspacePath directory) {

        public Source {
            if (repository.isBlank() || revision.isBlank()) {
                throw new IllegalArgumentException("Repositório e revisão são obrigatórios");
            }
            // Uma revisão que começa com "-" seria lida como opção pelo git.
            if (revision.startsWith("-")) {
                throw new IllegalArgumentException("Revisão inválida: " + revision);
            }
        }
    }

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
