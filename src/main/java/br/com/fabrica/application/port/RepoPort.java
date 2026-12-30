package br.com.fabrica.application.port;

import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.util.Collection;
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
     * Aplica numa cópia nova a mudança feita em outra, da mesma origem.
     *
     * @param except arquivos que ficam como estavam
     * @throws IllegalArgumentException se a mudança não couber nesta cópia
     */
    void apply(Path workspace, String patch, Collection<WorkspacePath> except);

    /** O commit exato para onde a revisão aponta agora. Uma tag ou branch pode mudar de lugar depois. */
    String commit(Source source);

    /** Copia os arquivos de uma pasta por cima de uma cópia, mantendo os caminhos. */
    void addFiles(Path workspace, Path folder);

    /** Apaga uma cópia feita por {@link #checkout}. Outra pasta é recusada. */
    void discard(Path workspace);

    /**
     * Uma mudança no alvo.
     *
     * @param changedFiles arquivos criados, alterados ou apagados, em ordem
     * @param extended os que já existiam e só ganharam linhas
     * @param rewritten os que já existiam e perderam ou mudaram alguma linha, ou foram apagados
     * @param patch a mudança em texto
     */
    record Diff(List<WorkspacePath> changedFiles, List<WorkspacePath> extended, List<WorkspacePath> rewritten,
            String patch) {

        public Diff {
            changedFiles = List.copyOf(changedFiles);
            extended = List.copyOf(extended);
            rewritten = List.copyOf(rewritten);
        }

        /** Mudança só com arquivos novos. */
        public Diff(List<WorkspacePath> changedFiles, String patch) {
            this(changedFiles, List.of(), List.of(), patch);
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
