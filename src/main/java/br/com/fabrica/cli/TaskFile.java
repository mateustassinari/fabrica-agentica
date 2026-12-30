package br.com.fabrica.cli;

import br.com.fabrica.application.HiddenTests;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Uma tarefa que se repete em rodadas, lida de um arquivo {@code .properties}. Fica junto da spec e dos
 * testes escondidos, fora do repositório público.
 *
 * @param revision tag, branch ou commit de partida
 */
record TaskFile(String name, String revision, String spec, HiddenTests.Suite hidden) {

    static TaskFile load(Path file) throws IOException {
        var properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        }
        Path base = file.toAbsolutePath();
        List<Path> folders = Arrays.stream(TargetProfile.required(properties, "hidden-files", file).split(",", -1))
                .map(folder -> base.resolveSibling(folder.strip()).normalize()).toList();
        for (Path folder : folders) {
            if (!Files.isDirectory(folder)) {
                throw new IllegalArgumentException("Pasta de testes escondidos não existe: " + folder);
            }
        }
        return new TaskFile(TargetProfile.required(properties, "name", file),
                TargetProfile.required(properties, "revision", file),
                Files.readString(base.resolveSibling(TargetProfile.required(properties, "spec", file))),
                new HiddenTests.Suite(folders,
                        List.of(TargetProfile.required(properties, "hidden-command", file).split("\\s+", -1)),
                        Integer.parseInt(TargetProfile.required(properties, "hidden-cases", file))));
    }
}
