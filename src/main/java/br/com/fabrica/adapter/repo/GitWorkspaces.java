package br.com.fabrica.adapter.repo;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Cópia isolada do alvo (ADR 4): só a pasta pedida, em um Git novo com um commit só, sem histórico,
 * sem tags e sem remoto.
 *
 * <p>Cada pasta de trabalho tem uma cópia de referência ao lado ({@code <pasta>.baseline}), fora do
 * alcance do agente no fluxo normal. O diff sai sempre dela: se o agente fizer commit, desfizer o
 * commit ou mexer na configuração do Git da pasta, o diff continua comparando com o ponto de partida,
 * e nenhum comando configurado pelo agente roda aqui.
 */
public final class GitWorkspaces implements RepoPort {

    private static final String BASELINE_SUFFIX = ".baseline";
    private static final String BASELINE_REF = "refs/fabrica/baseline";
    private static final String MESSAGE = "Ponto de partida";
    private static final String SYMLINK_MODE = "120000";
    private static final String SUBMODULE_MODE = "160000";
    private static final List<String> STABLE_OUTPUT = List.of("-c", "core.quotepath=false", "-c", "core.autocrlf=false");

    private final Path root;

    /** @param root pasta onde as cópias são criadas, fora de qualquer repositório */
    public GitWorkspaces(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public Path checkout(Source source) {
        Path repository = repository(source);
        String gitDir = GitCommand.run(repository, List.of("rev-parse", "--absolute-git-dir")).strip();
        String commit = resolve(repository, source.revision());
        String tree = commit + (source.directory() == null ? "^{tree}" : ":" + source.directory().value());
        requireTreeWithPlainFiles(repository, tree, source);

        try {
            Files.createDirectories(root);
            Path workspace = Files.createTempDirectory(root, "workspace-");
            Path baseline = workspace.resolveSibling(workspace.getFileName() + BASELINE_SUFFIX);
            Path index = Files.createTempFile(root, "checkout-", ".index");
            try {
                // Índice temporário: o repositório de origem não muda, nem o índice dele.
                Map<String, String> fromSource = Map.of("GIT_DIR", gitDir, "GIT_INDEX_FILE", index.toString());
                Files.delete(index);
                GitCommand.run(workspace, List.of("read-tree", tree), fromSource);
                GitCommand.run(workspace, List.of("checkout-index", "--all", "--prefix=" + workspace + "/"), fromSource);
            } finally {
                Files.deleteIfExists(index);
            }

            GitCommand.run(workspace, List.of("init", "--quiet", "--initial-branch=main"));
            GitCommand.run(workspace, List.of("add", "--all", "--force"));
            GitCommand.run(workspace, List.of("commit", "--quiet", "--no-verify", "--message=" + MESSAGE));
            String start = GitCommand.run(workspace, List.of("rev-parse", "HEAD")).strip();

            GitCommand.run(root, List.of("init", "--quiet", "--bare", baseline.toString()));
            Map<String, String> shadow = shadow(baseline, workspace, baseline.resolve("index"));
            GitCommand.run(workspace, List.of("add", "--all", "--force"), shadow);
            GitCommand.run(workspace, List.of("commit", "--quiet", "--no-verify", "--message=" + MESSAGE), shadow);
            String reference = GitCommand.run(workspace, List.of("rev-parse", "HEAD"), shadow).strip();
            GitCommand.run(workspace, List.of("update-ref", BASELINE_REF, reference), shadow);
            if (!reference.equals(start)) {
                throw new IllegalStateException("A cópia de referência não ficou igual à pasta de trabalho");
            }
            return workspace;
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível criar a pasta de trabalho", e);
        }
    }

    private static Path repository(Source source) {
        Path repository = Path.of(source.repository()).toAbsolutePath().normalize();
        if (!Files.isDirectory(repository)) {
            throw new IllegalArgumentException("Repositório não encontrado: " + repository);
        }
        return repository;
    }

    @Override
    public String commit(Source source) {
        return resolve(repository(source), source.revision());
    }

    @Override
    public void addFiles(Path workspace, Path folder) {
        requireCheckout(workspace);
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path target = workspace.resolve(folder.relativize(file).toString());
                Files.createDirectories(target.getParent());
                Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível copiar " + folder, e);
        }
    }

    @Override
    public Diff diff(Path workspace) {
        Path folder = workspace.toAbsolutePath().normalize();
        Path baseline = folder.resolveSibling(folder.getFileName() + BASELINE_SUFFIX);
        if (!Files.isDirectory(baseline) || !Files.isDirectory(folder)) {
            throw new IllegalArgumentException("Pasta que não veio de um checkout: " + workspace);
        }
        Path index = baseline.resolve("diff.index");
        try {
            Files.deleteIfExists(index);
            Map<String, String> shadow = shadow(baseline, folder, index);
            String start = GitCommand.run(folder, List.of("rev-parse", "--verify", BASELINE_REF), shadow).strip();
            GitCommand.run(folder, List.of("read-tree", start), shadow);
            GitCommand.run(folder, List.of("add", "--all"), shadow);

            List<String> compare = List.of("diff", "--cached", "--no-renames", "--no-ext-diff", "--no-textconv");
            String names = GitCommand.run(folder, concat(STABLE_OUTPUT, compare, List.of("--name-only", "-z", start)), shadow);
            String patch = GitCommand.run(folder, concat(STABLE_OUTPUT, compare, List.of("--binary", start)), shadow);
            List<WorkspacePath> changed = Arrays.stream(names.split("\0", -1))
                    .filter(name -> !name.isEmpty())
                    .map(WorkspacePath::new)
                    .sorted()
                    .toList();
            // Só os arquivos que já existiam: linhas acrescentadas, linhas tiradas e caminho.
            String counts = GitCommand.run(folder, concat(STABLE_OUTPUT, compare,
                    List.of("--minimal", "--diff-filter=a", "--numstat", "-z", start)), shadow);
            List<WorkspacePath> extended = new ArrayList<>();
            List<WorkspacePath> rewritten = new ArrayList<>();
            for (String line : counts.split("\0", -1)) {
                if (!line.isEmpty()) {
                    String[] parts = line.split("\t", 3);
                    // Arquivo binário vem com "-" no lugar dos números, e troca só de permissão, com 0 e 0.
                    boolean onlyAdded = parts[1].equals("0") && !parts[0].equals("0");
                    (onlyAdded ? extended : rewritten).add(new WorkspacePath(parts[2]));
                }
            }
            return new Diff(changed, extended, rewritten, patch);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteQuietly(index);
        }
    }

    @Override
    public void apply(Path workspace, String patch, Collection<WorkspacePath> except) {
        requireCheckout(workspace);
        List<String> command = new ArrayList<>(List.of("apply", "--binary", "--whitespace=nowarn"));
        except.forEach(path -> command.add("--exclude=" + literal(path)));
        try {
            Path file = Files.createTempFile("fabrica-", ".patch");
            try {
                Files.writeString(file, patch);
                command.add(file.toString());
                GitCommand.run(workspace, command);
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GitCommand.GitException e) {
            throw new IllegalArgumentException("A mudança não cabe nesta cópia: " + e.getMessage(), e);
        }
    }

    /** O {@code --exclude} do git lê curingas: aqui, cada caminho vale só por ele mesmo. */
    private static String literal(WorkspacePath path) {
        return path.value().replaceAll("[*?\\[\\]]", "\\\\$0");
    }

    @Override
    public void discard(Path workspace) {
        Path baseline = requireCheckout(workspace);
        deleteTree(workspace.toAbsolutePath().normalize());
        deleteTree(baseline);
    }

    /** Confere que a pasta é uma cópia criada aqui e devolve a referência dela. */
    private Path requireCheckout(Path workspace) {
        Path folder = workspace.toAbsolutePath().normalize();
        Path baseline = folder.resolveSibling(folder.getFileName() + BASELINE_SUFFIX);
        if (!root.equals(folder.getParent()) || !Files.isDirectory(baseline) || !Files.isDirectory(folder)) {
            throw new IllegalArgumentException("Pasta que não veio de um checkout: " + workspace);
        }
        return baseline;
    }

    /** Um link é apagado como link: o que ele aponta não é tocado. */
    private static void deleteTree(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível apagar a cópia " + folder, e);
        }
    }

    /** O commit exato da revisão. {@code --end-of-options} impede que a revisão seja lida como opção. */
    private static String resolve(Path repository, String revision) {
        try {
            return GitCommand.run(repository, List.of("rev-parse", "--verify", "--quiet", "--end-of-options",
                    revision + "^{commit}")).strip();
        } catch (GitCommand.GitException e) {
            throw new IllegalArgumentException("Revisão não existe: " + revision, e);
        }
    }

    /** Links simbólicos e submódulos apontariam para fora da cópia: o alvo não pode ter nenhum. */
    private static void requireTreeWithPlainFiles(Path repository, String tree, Source source) {
        String entries;
        try {
            if (!GitCommand.run(repository, List.of("cat-file", "-t", tree)).strip().equals("tree")) {
                throw new IllegalArgumentException("Não é uma pasta: " + source.directory());
            }
            entries = GitCommand.run(repository, List.of("ls-tree", "-r", "-z", "--full-tree", tree));
        } catch (GitCommand.GitException e) {
            throw new IllegalArgumentException("Pasta não existe na revisão: " + source.directory(), e);
        }
        for (String entry : entries.split("\0", -1)) {
            if (entry.startsWith(SYMLINK_MODE) || entry.startsWith(SUBMODULE_MODE)) {
                throw new IllegalArgumentException("O alvo tem link simbólico ou submódulo, que a cópia não aceita: "
                        + entry.substring(entry.indexOf('\t') + 1));
            }
        }
    }

    /** O Git de referência, com a pasta de trabalho como árvore. A configuração da pasta não é lida. */
    private static Map<String, String> shadow(Path baseline, Path workspace, Path index) {
        return Map.of("GIT_DIR", baseline.toString(), "GIT_WORK_TREE", workspace.toString(),
                "GIT_INDEX_FILE", index.toString());
    }

    @SafeVarargs
    private static List<String> concat(List<String>... parts) {
        return Arrays.stream(parts).flatMap(List::stream).toList();
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            // Índice temporário: o próximo diff apaga antes de usar.
        }
    }
}
