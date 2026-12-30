package br.com.fabrica.cli;

import br.com.fabrica.adapter.model.ReplayAgent;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/** {@code fabrica verify}: confere de novo um trabalho guardado, sem chamar a IA. */
@Component
@Command(
        name = "verify",
        mixinStandardHelpOptions = true,
        description = "Roda o Verificador sobre um trabalho guardado, sem IA. O resultado entra no registro, sem apagar "
                + "os anteriores. Sai com 0 se aprovado, 1 se reprovado e 3 se não deu para verificar.")
public class VerifyCommand implements Callable<Integer> {

    private final VerificationStep verification;

    @Spec
    private @Nullable CommandSpec commandSpec;

    @Option(names = "--target", required = true, description = "Arquivo do alvo, em config/targets")
    private @Nullable Path target;

    @Option(names = "--trial", required = true, description = "Pasta do registro do trabalho")
    private @Nullable Path trial;

    @Option(names = "--verify-timeout-minutes", defaultValue = "30",
            description = "Tempo máximo de cada build (padrão: ${DEFAULT-VALUE})")
    private int verifyTimeoutMinutes = 30;

    public VerifyCommand(VerificationStep verification) {
        this.verification = verification;
    }

    @Override
    public Integer call() throws IOException {
        Path folder = Objects.requireNonNull(trial, "obrigatório no picocli");
        TargetProfile profile = TargetProfile.load(Objects.requireNonNull(target, "obrigatório no picocli"));
        var recording = ReplayAgent.Recording.load(folder);
        PrintWriter out = Objects.requireNonNull(commandSpec, "o picocli injeta o spec").commandLine().getOut();
        return verification.run(out, profile, recording.source(), recording.patch(), folder,
                Duration.ofMinutes(verifyTimeoutMinutes));
    }
}
