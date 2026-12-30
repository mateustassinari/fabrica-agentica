package br.com.fabrica.application;

import br.com.fabrica.application.Verification.Build;
import br.com.fabrica.application.Verification.Scope;
import br.com.fabrica.application.Verification.Verdict;
import br.com.fabrica.application.port.BuildPort;
import br.com.fabrica.application.port.BuildPort.BuildRun;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * O Verificador (ADR 11): confere, sem IA, a mudança que um agente entregou. Ele não olha a pasta do
 * agente: monta a mudança em uma cópia limpa do alvo e roda o build completo nela.
 */
@Service
public class Verifier {

    /** O build e mais duas tentativas, quando a falha é da máquina. */
    static final int MAX_ATTEMPTS = 3;

    /** Os hashes abreviados do git mudam de tamanho de uma cópia para outra, com o mesmo conteúdo. */
    private static final Pattern GIT_INDEX_LINE = Pattern.compile("(?m)^index [0-9a-f]+\\.\\.[0-9a-f]+");

    private final RepoPort repo;
    private final BuildPort build;
    private final Clock clock;

    public Verifier(RepoPort repo, BuildPort build, Clock clock) {
        this.repo = repo;
        this.build = build;
        this.clock = clock;
    }

    /**
     * Pedido de verificação.
     *
     * @param source de onde a mudança partiu
     * @param patch a mudança
     * @param tests padrões dos arquivos de teste do alvo
     * @param command o build completo
     * @param timeout tempo máximo de cada build
     */
    public record Request(RepoPort.Source source, String patch, ProtectedPaths protectedPaths, ProtectedPaths tests,
            List<String> command, Duration timeout) {

        public Request {
            command = List.copyOf(command);
        }
    }

    public Verification verify(Request request) {
        Instant started = Instant.now(clock);
        List<Build> builds = new ArrayList<>();
        Conclusion conclusion = conclude(request, builds);
        return new Verification(conclusion.verdict(), ContentHash.of(request.patch()), conclusion.reasons(), builds,
                Duration.between(started, Instant.now(clock)));
    }

    private record Conclusion(Verdict verdict, List<String> reasons) {

        static final Conclusion APPROVED = new Conclusion(Verdict.APPROVED, List.of());
    }

    private Conclusion conclude(Request request, List<Build> builds) {
        if (request.patch().isBlank()) {
            return new Conclusion(Verdict.REJECTED, List.of("Nenhum arquivo mudou"));
        }
        RepoPort.Diff diff;
        Path delivered = repo.checkout(request.source());
        try {
            repo.apply(delivered, request.patch(), List.of());
            diff = repo.diff(delivered);
        } catch (IllegalArgumentException e) {
            return notReproduced(String.valueOf(e.getMessage()));
        } finally {
            repo.discard(delivered);
        }
        if (!withoutGitHashes(diff.patch()).equals(withoutGitHashes(request.patch()))) {
            return notReproduced("a cópia limpa ficou diferente do que foi entregue");
        }
        List<String> violations = violations(request, diff);
        if (!violations.isEmpty()) {
            return new Conclusion(Verdict.REJECTED, violations);
        }
        Conclusion complete = build(request, Scope.DELIVERED, List.of(), builds);
        if (complete.verdict() != Verdict.APPROVED || !needsOriginalTests(request, diff)) {
            return complete;
        }
        return build(request, Scope.ORIGINAL_TESTS, request.tests().touchedBy(diff.changedFiles()), builds);
    }

    private static List<String> violations(Request request, RepoPort.Diff diff) {
        List<String> violations = new ArrayList<>();
        request.protectedPaths().touchedBy(diff.changedFiles())
                .forEach(path -> violations.add("Caminho protegido alterado: " + path));
        request.tests().touchedBy(diff.rewritten())
                .forEach(path -> violations.add("Teste que já existia perdeu ou mudou linhas: " + path));
        return violations;
    }

    /**
     * Uma linha a mais basta para desligar um teste antigo, como um {@code @Disabled} em cima dele, e um
     * arquivo de configuração de testes desliga todos. Quando isso é possível, os testes antigos rodam de
     * novo do jeito que eram.
     */
    private static boolean needsOriginalTests(Request request, RepoPort.Diff diff) {
        List<WorkspacePath> tests = request.tests().touchedBy(diff.changedFiles());
        boolean onlyTests = tests.size() == diff.changedFiles().size();
        return !onlyTests && tests.stream().anyMatch(path -> diff.extended().contains(path) || !isCode(path));
    }

    private static boolean isCode(WorkspacePath path) {
        return path.value().endsWith(".java") || path.value().endsWith(".kt");
    }

    /**
     * Roda o build até ele dar uma resposta sobre o código, ou até acabarem as tentativas. Cada tentativa
     * parte de uma cópia nova, sem nada da anterior.
     */
    private Conclusion build(Request request, Scope scope, List<WorkspacePath> except, List<Build> builds) {
        List<String> problems = List.of();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            BuildRun run = buildOnce(request, except);
            builds.add(new Build(scope, run));
            problems = run.problems();
            switch (run.outcome()) {
                case GREEN -> {
                    return Conclusion.APPROVED;
                }
                case RED -> {
                    return new Conclusion(Verdict.REJECTED, prepend(scope == Scope.DELIVERED
                            ? "O build completo falhou"
                            : "O build falhou com os testes antigos do jeito que eram", problems));
                }
                case INFRASTRUCTURE -> {
                    // Tenta de novo.
                }
            }
        }
        return new Conclusion(Verdict.INCONCLUSIVE,
                prepend("A máquina falhou nas " + MAX_ATTEMPTS + " tentativas de build", problems));
    }

    private BuildRun buildOnce(Request request, List<WorkspacePath> except) {
        Path workspace = repo.checkout(request.source());
        try {
            repo.apply(workspace, request.patch(), except);
            return build.run(workspace, request.command(), request.timeout());
        } finally {
            repo.discard(workspace);
        }
    }

    private static Conclusion notReproduced(String reason) {
        return new Conclusion(Verdict.INCONCLUSIVE, List.of("A mudança não pôde ser reproduzida: " + reason));
    }

    private static String withoutGitHashes(String patch) {
        return GIT_INDEX_LINE.matcher(patch).replaceAll("index");
    }

    private static List<String> prepend(String first, List<String> rest) {
        List<String> all = new ArrayList<>(List.of(first));
        all.addAll(rest);
        return all;
    }
}
