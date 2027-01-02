package br.com.fabrica;

import br.com.fabrica.cli.FabricaCommand;
import br.com.fabrica.cli.ResumeCommand;
import br.com.fabrica.cli.RoundCommand;
import br.com.fabrica.cli.RunsCommand;
import br.com.fabrica.cli.ScoreCommand;
import br.com.fabrica.cli.SoloCommand;
import br.com.fabrica.cli.SpecCommand;
import br.com.fabrica.cli.SpringCommandFactory;
import br.com.fabrica.cli.TryCommand;
import br.com.fabrica.cli.VerifyCommand;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import picocli.CommandLine;

/**
 * Ponto de entrada: sobe o Spring (sem servidor web), executa o comando pedido e termina com o
 * código de saída do comando, para scripts e CI saberem se deu certo.
 */
@SpringBootApplication
public class FabricaApplication implements CommandLineRunner, ExitCodeGenerator {

    private final FabricaCommand command;
    private final SpringCommandFactory factory;
    private final TryCommand tryCommand;
    private final SpecCommand specCommand;
    private final ResumeCommand resumeCommand;
    private final RunsCommand runsCommand;
    private final SoloCommand soloCommand;
    private final VerifyCommand verifyCommand;
    private final RoundCommand roundCommand;
    private final ScoreCommand scoreCommand;
    private int exitCode;

    public FabricaApplication(FabricaCommand command, SpringCommandFactory factory, TryCommand tryCommand,
            SpecCommand specCommand, ResumeCommand resumeCommand, RunsCommand runsCommand, SoloCommand soloCommand,
            VerifyCommand verifyCommand, RoundCommand roundCommand, ScoreCommand scoreCommand) {
        this.command = command;
        this.factory = factory;
        this.tryCommand = tryCommand;
        this.specCommand = specCommand;
        this.resumeCommand = resumeCommand;
        this.runsCommand = runsCommand;
        this.soloCommand = soloCommand;
        this.verifyCommand = verifyCommand;
        this.roundCommand = roundCommand;
        this.scoreCommand = scoreCommand;
    }

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(FabricaApplication.class, args)));
    }

    @Override
    public void run(String... args) {
        exitCode = new CommandLine(command, factory).addSubcommand(tryCommand).addSubcommand(specCommand)
                .addSubcommand(resumeCommand).addSubcommand(runsCommand)
                .addSubcommand(soloCommand).addSubcommand(verifyCommand).addSubcommand(roundCommand)
                .addSubcommand(scoreCommand).execute(args);
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
