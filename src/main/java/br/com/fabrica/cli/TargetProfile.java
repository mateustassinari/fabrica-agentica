package br.com.fabrica.cli;

import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.WorkspacePath;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import org.jspecify.annotations.Nullable;

/**
 * O que a Fábrica precisa saber de um alvo, lido de {@code config/targets}. Fica em arquivo, e não no
 * código, porque a Fábrica não conhece nenhum alvo (constituição, F11).
 *
 * @param directory pasta do alvo dentro do repositório; {@code null} para o repositório inteiro
 * @param afterEdit comando que roda depois de cada arquivo Java alterado; vazio se o alvo não tiver
 * @param beforeFinish comando que roda quando o agente tenta terminar
 * @param commands comandos que o agente pode rodar por conta própria
 * @param verify build completo, que o Verificador roda em uma cópia limpa
 * @param tests padrões dos arquivos de teste, no mesmo formato dos caminhos protegidos
 */
record TargetProfile(@Nullable WorkspacePath directory, ProtectedPaths protectedPaths, List<String> afterEdit,
        List<String> beforeFinish, List<String> commands, List<String> verify, ProtectedPaths tests) {

    static TargetProfile load(Path file) throws IOException {
        var properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        }
        String directory = properties.getProperty("directory", "").strip();
        Path protectedPaths = file.toAbsolutePath().resolveSibling(required(properties, "protected-paths", file));
        return new TargetProfile(directory.isEmpty() ? null : new WorkspacePath(directory),
                ProtectedPaths.parse(Files.readString(protectedPaths)),
                properties.getProperty("after-edit", "").isBlank() ? List.of() : words(required(properties, "after-edit", file)),
                words(required(properties, "before-finish", file)),
                items(required(properties, "commands", file)),
                words(required(properties, "verify", file)),
                ProtectedPaths.of(items(required(properties, "tests", file))));
    }

    private static List<String> items(String list) {
        return Arrays.stream(list.split(",", -1)).map(String::strip).toList();
    }

    static String required(Properties properties, String name, Path file) {
        String value = properties.getProperty(name, "").strip();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Falta " + name + " em " + file);
        }
        return value;
    }

    private static List<String> words(String command) {
        return List.of(command.split("\\s+", -1));
    }
}
