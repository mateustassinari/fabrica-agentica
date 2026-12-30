package br.com.fabrica.adapter.archive;

import br.com.fabrica.application.Attempt;
import br.com.fabrica.application.Attempt.Grade;
import br.com.fabrica.application.port.RoundArchive;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uma pasta por rodada: {@code round.json} (a configuração) e {@code attempts.jsonl} (uma linha quando a
 * tentativa começa e outra quando termina). O arquivo só cresce: nenhuma linha é mudada depois, e uma
 * tentativa interrompida continua aparecendo.
 */
public final class FileRoundArchive implements RoundArchive {

    private static final String SETTINGS = "round.json";
    private static final String ATTEMPTS = "attempts.jsonl";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path root;

    public FileRoundArchive(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public Journal open(Settings settings) {
        try {
            Path folder = Files.createDirectories(root.resolve(settings.id()));
            // Uma rodada por vez: duas juntas disputariam a memória da máquina e mudariam os tempos.
            FileChannel channel = FileChannel.open(root.resolve(".lock"), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE);
            if (!locked(channel)) {
                channel.close();
                throw new IllegalStateException("Outra rodada está em andamento nesta máquina");
            }
            if (!Files.exists(folder.resolve(SETTINGS))) {
                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("id", settings.id());
                summary.put("task", settings.task());
                summary.put("model", settings.model());
                summary.put("commit", settings.commit());
                summary.put("hiddenCases", settings.hiddenCases());
                Files.writeString(folder.resolve(SETTINGS), JSON.writeValueAsString(summary));
            }
            return new FileJournal(folder, channel);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível abrir a rodada", e);
        }
    }

    /** A trava vale até o arquivo ser fechado, mesmo que a Fábrica caia. */
    private static boolean locked(FileChannel channel) throws IOException {
        try {
            FileLock lock = channel.tryLock();
            return lock != null;
        } catch (OverlappingFileLockException e) {
            return false;
        }
    }

    @Override
    public List<Saved> list() {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> folders = Files.list(root)) {
            List<Saved> saved = new ArrayList<>();
            for (Path folder : folders.filter(each -> Files.exists(each.resolve(SETTINGS))).sorted().toList()) {
                JsonNode json = JSON.readTree(Files.readString(folder.resolve(SETTINGS)));
                saved.add(new Saved(new Settings(json.path("id").asString(), json.path("task").asString(),
                        json.path("model").asString(), json.path("commit").asString(), json.path("hiddenCases").asInt()),
                        read(folder)));
            }
            return saved;
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler as rodadas", e);
        }
    }

    private static List<Attempt> read(Path folder) throws IOException {
        Path file = folder.resolve(ATTEMPTS);
        if (!Files.exists(file)) {
            return List.of();
        }
        var attempts = new TreeMap<Integer, Attempt>();
        for (String line : Files.readAllLines(file)) {
            JsonNode json = JSON.readTree(line);
            int number = json.path("number").asInt();
            attempts.put(number, json.has("grade") ? attempt(number, json) : Attempt.interrupted(number));
        }
        return List.copyOf(attempts.values());
    }

    private static Attempt attempt(int number, JsonNode json) {
        List<String> reasons = new ArrayList<>();
        json.path("reasons").forEach(reason -> reasons.add(reason.asString()));
        return new Attempt(number, Grade.valueOf(json.path("grade").asString()), json.path("trial").asString(),
                json.path("hiddenPassed").asInt(), json.path("tokens").asLong(),
                new BigDecimal(json.path("costUsd").asString()), Duration.ofMillis(json.path("tookMillis").asLong()),
                json.path("returns").asLong(), reasons);
    }

    private static final class FileJournal implements Journal {

        private final Path folder;
        private final FileChannel lock;

        FileJournal(Path folder, FileChannel lock) {
            this.folder = folder;
            this.lock = lock;
        }

        @Override
        public List<Attempt> attempts() {
            try {
                return read(folder);
            } catch (IOException e) {
                throw new UncheckedIOException("Não foi possível ler as tentativas", e);
            }
        }

        @Override
        public void started(int number) {
            append(Map.of("number", number));
        }

        @Override
        public void finished(Attempt attempt, String hiddenLog) {
            try {
                if (!hiddenLog.isEmpty()) {
                    Files.writeString(folder.resolve("attempt-" + attempt.number() + "-hidden-tests.log"), hiddenLog);
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Não foi possível guardar a saída dos testes escondidos", e);
            }
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("number", attempt.number());
            line.put("grade", attempt.grade().name());
            line.put("trial", attempt.trial());
            line.put("hiddenPassed", attempt.hiddenPassed());
            line.put("tokens", attempt.tokens());
            line.put("costUsd", attempt.costUsd().toPlainString());
            line.put("tookMillis", attempt.took().toMillis());
            line.put("returns", attempt.returns());
            line.put("reasons", attempt.reasons());
            append(line);
        }

        private void append(Map<String, Object> line) {
            try {
                Files.writeString(folder.resolve(ATTEMPTS), JSON.writeValueAsString(line) + "\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new UncheckedIOException("Não foi possível guardar a tentativa", e);
            }
        }

        @Override
        public void close() {
            try {
                lock.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
