package br.com.fabrica.fake;

import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.RepoPort.Source;
import br.com.fabrica.contract.RepoPortContract;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

class FakeRepoTest extends RepoPortContract {

    @TempDir
    private Path temp;

    private FakeRepo repo;

    @BeforeEach
    void createRepository() {
        repo = new FakeRepo(temp);
    }

    @Override
    protected Source sourceWith(Map<String, String> files, @Nullable WorkspacePath directory) {
        repo.revision("alvo", "v1", files);
        return new Source("alvo", "v1", directory);
    }

    @Override
    protected RepoPort repo() {
        return repo;
    }
}
