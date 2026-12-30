package br.com.fabrica.cli;

import br.com.fabrica.application.Verification;
import br.com.fabrica.application.Verifier;
import br.com.fabrica.application.port.BuildPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.application.port.VerificationArchive;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Verifica uma mudança, guarda o resultado e mostra no terminal. Igual no fim do {@code solo} e no {@code verify}. */
@Component
public class VerificationStep {

    private final ObjectProvider<Verifier> verifier;
    private final ObjectProvider<VerificationArchive> archive;

    VerificationStep(ObjectProvider<Verifier> verifier, ObjectProvider<VerificationArchive> archive) {
        this.verifier = verifier;
        this.archive = archive;
    }

    /** Devolve o código de saída: 0 aprovado, 1 reprovado, 3 não deu para verificar (2 é erro de uso no picocli). */
    int run(PrintWriter out, TargetProfile profile, RepoPort.Source source, String patch, Path trial,
            Duration timeout) {
        out.printf("Verificando em uma cópia limpa: %s%n", String.join(" ", profile.verify()));
        out.flush();
        Verification verification = verifier.getObject().verify(new Verifier.Request(source, patch,
                profile.protectedPaths(), profile.tests(), profile.verify(), timeout));
        Path record = archive.getObject().save(trial, verification);
        for (Verification.Build build : verification.builds()) {
            BuildPort.BuildRun run = build.run();
            out.printf("Build %s: %s em %d s, %d testes, %d com falha, %d pulados%n",
                    build.scope() == Verification.Scope.DELIVERED ? "da entrega" : "com os testes antigos originais",
                    switch (run.outcome()) {
                        case GREEN -> "verde";
                        case RED -> "vermelho";
                        case INFRASTRUCTURE -> "falha da máquina";
                    }, run.took().toSeconds(), run.tests().total(), run.tests().failed(), run.tests().skipped());
        }
        out.printf("Verificador: %s%n", switch (verification.verdict()) {
            case APPROVED -> "APROVADO";
            case REJECTED -> "REPROVADO";
            case INCONCLUSIVE -> "NÃO DEU PARA VERIFICAR";
        });
        verification.reasons().forEach(reason -> out.printf("  %s%n", reason));
        out.printf("Verificação: %s%n", record);
        out.flush();
        return switch (verification.verdict()) {
            case APPROVED -> 0;
            case REJECTED -> 1;
            case INCONCLUSIVE -> 3;
        };
    }
}
