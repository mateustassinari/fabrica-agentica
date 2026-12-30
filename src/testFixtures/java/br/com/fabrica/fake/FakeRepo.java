package br.com.fabrica.fake;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * Repositório sem Git: cada revisão é um mapa de arquivos, copiado para uma pasta temporária do teste.
 * O diff compara a pasta com o mapa original.
 */
public final class FakeRepo implements RepoPort {

    private final Path root;
    private final Map<String, SortedMap<WorkspacePath, String>> revisions = new HashMap<>();
    private final Map<Path, SortedMap<WorkspacePath, String>> checkouts = new HashMap<>();
    /** O que cada patch devolvido por {@link #diff} muda: o texto novo, ou {@code null} se apagou. */
    private final Map<String, SortedMap<WorkspacePath, @Nullable String>> patches = new HashMap<>();

    /** @param root pasta temporária do teste ({@code @TempDir}), apagada pelo JUnit */
    public FakeRepo(Path root) {
        this.root = root;
    }

    public FakeRepo revision(String repository, String revision, Map<String, String> files) {
        var content = new TreeMap<WorkspacePath, String>();
        files.forEach((path, text) -> content.put(new WorkspacePath(path), text));
        revisions.put(repository + "@" + revision, content);
        return this;
    }

    @Override
    public Path checkout(Source source) {
        var all = revisions.get(source.repository() + "@" + source.revision());
        if (all == null) {
            throw new IllegalArgumentException("Revisão não existe: " + source.repository() + "@" + source.revision());
        }
        var files = only(all, source.directory());
        try {
            Path workspace = Files.createTempDirectory(root, "workspace");
            for (var file : files.entrySet()) {
                Path target = workspace.resolve(file.getKey().value());
                Files.createDirectories(target.getParent());
                Files.writeString(target, file.getValue());
            }
            checkouts.put(workspace, files);
            return workspace;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Diff diff(Path workspace) {
        var before = checkouts.get(workspace);
        if (before == null) {
            throw new IllegalArgumentException("Pasta que não veio deste repositório: " + workspace);
        }
        var after = read(workspace);
        var paths = new TreeSet<>(before.keySet());
        paths.addAll(after.keySet());

        List<WorkspacePath> changed = new ArrayList<>();
        List<WorkspacePath> extended = new ArrayList<>();
        List<WorkspacePath> rewritten = new ArrayList<>();
        var contents = new TreeMap<WorkspacePath, @Nullable String>();
        var patch = new StringBuilder();
        for (WorkspacePath path : paths) {
            String old = before.get(path);
            String current = after.get(path);
            if (old == null || !old.equals(current)) {
                changed.add(path);
                contents.put(path, current);
                if (old != null) {
                    (current != null && onlyAdds(old, current) ? extended : rewritten).add(path);
                }
                patch.append("=== ").append(path).append('\n')
                        .append(current == null ? "(apagado)" : current).append('\n');
            }
        }
        patches.put(patch.toString(), contents);
        return new Diff(changed, extended, rewritten, patch.toString());
    }

    /** As linhas antigas continuam todas lá, na mesma ordem. */
    private static boolean onlyAdds(String old, String current) {
        var remaining = new ArrayList<>(old.lines().toList());
        for (String line : current.lines().toList()) {
            if (!remaining.isEmpty() && remaining.getFirst().equals(line)) {
                remaining.removeFirst();
            }
        }
        return remaining.isEmpty();
    }

    @Override
    public void apply(Path workspace, String patch, Collection<WorkspacePath> except) {
        requireCheckout(workspace);
        var contents = patches.get(patch);
        if (contents == null) {
            throw new IllegalArgumentException("A mudança não cabe nesta cópia");
        }
        try {
            for (var change : contents.entrySet()) {
                Path file = workspace.resolve(change.getKey().value());
                if (except.contains(change.getKey())) {
                    continue;
                }
                if (change.getValue() == null) {
                    Files.delete(file);
                } else {
                    Files.createDirectories(file.getParent());
                    Files.writeString(file, change.getValue());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String commit(Source source) {
        if (!revisions.containsKey(source.repository() + "@" + source.revision())) {
            throw new IllegalArgumentException("Revisão não existe: " + source.revision());
        }
        return source.revision();
    }

    @Override
    public void addFiles(Path workspace, Path folder) {
        requireCheckout(workspace);
        read(folder).forEach((path, content) -> {
            try {
                Path target = workspace.resolve(path.value());
                Files.createDirectories(target.getParent());
                Files.writeString(target, content);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Override
    public void discard(Path workspace) {
        requireCheckout(workspace);
        try (var walk = Files.walk(workspace)) {
            for (Path file : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        checkouts.remove(workspace);
    }

    private void requireCheckout(Path workspace) {
        if (!checkouts.containsKey(workspace)) {
            throw new IllegalArgumentException("Pasta que não veio deste repositório: " + workspace);
        }
    }

    /** Os arquivos da pasta pedida, com o caminho relativo a ela, como na cópia real. */
    private static SortedMap<WorkspacePath, String> only(
            SortedMap<WorkspacePath, String> files, @Nullable WorkspacePath directory) {
        if (directory == null) {
            return files;
        }
        String prefix = directory.value() + "/";
        var inside = new TreeMap<WorkspacePath, String>();
        files.forEach((path, text) -> {
            if (path.value().startsWith(prefix)) {
                inside.put(new WorkspacePath(path.value().substring(prefix.length())), text);
            }
        });
        if (inside.isEmpty()) {
            throw new IllegalArgumentException("Pasta não existe na revisão: " + directory);
        }
        return inside;
    }

    private static SortedMap<WorkspacePath, String> read(Path workspace) {
        var files = new TreeMap<WorkspacePath, String>();
        try (var walk = Files.walk(workspace)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String relative = workspace.relativize(file).toString().replace('\\', '/');
                files.put(new WorkspacePath(relative), Files.readString(file));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }
}
