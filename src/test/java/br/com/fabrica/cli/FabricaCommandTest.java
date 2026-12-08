package br.com.fabrica.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

/** O comando sem Spring: rápido, só a interface de linha de comando. */
class FabricaCommandTest {

    @Test
    void helpDescribesTheFactory() {
        var output = new StringWriter();
        var cli = new CommandLine(new FabricaCommand()).setOut(new PrintWriter(output));

        int exitCode = cli.execute("--help");

        assertThat(exitCode).isZero();
        assertThat(output.toString()).contains("Usage: fabrica", "PR para revisão humana");
    }

    @Test
    void unknownOptionFailsWithUsageError() {
        var cli = new CommandLine(new FabricaCommand()).setErr(new PrintWriter(new StringWriter()));

        assertThat(cli.execute("--nope")).isEqualTo(CommandLine.ExitCode.USAGE);
    }
}
