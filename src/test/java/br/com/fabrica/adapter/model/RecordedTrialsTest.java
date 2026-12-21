package br.com.fabrica.adapter.model;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.port.AgentPort;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** As tentativas publicadas em {@code examples/trials} carregam e não levam dados de quem rodou. */
class RecordedTrialsTest {

    private static final Path EXAMPLES = Path.of("examples/trials");

    static Stream<Path> recordings() throws IOException {
        try (var folders = Files.list(EXAMPLES)) {
            return folders.filter(Files::isDirectory).sorted().toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("recordings")
    void recordingLoadsAndCanBeReplayed(Path folder) {
        var recording = ReplayAgent.Recording.load(folder);

        assertThat(recording.result().outcome()).isEqualTo(AgentPort.Outcome.COMPLETED);
        assertThat(recording.result().steps()).isNotEmpty();
        assertThat(recording.result().transcript()).isNotEmpty();
        assertThat(recording.patch()).isNotBlank();
        assertThat(recording.source().revision()).isNotBlank();
    }

    @ParameterizedTest
    @MethodSource("recordings")
    void recordingHasNothingOfTheMachineNorTheAccount(Path folder) throws IOException {
        for (String file : List.of("trial.json", "transcript.jsonl", "diff.patch")) {
            assertThat(Files.readString(folder.resolve(file))).as(file)
                    .doesNotContain("/home/", "/Users/", "C:\\\\", "session_id", "credential", "rate_limit",
                            "\"plugins\"", "\"environment\"", ".fabrica/");
        }
    }
}
