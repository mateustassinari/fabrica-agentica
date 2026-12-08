package br.com.fabrica.cli;

import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;

/**
 * Comando raiz {@code fabrica}. Os subcomandos ({@code run}, {@code approve}, {@code resume},
 * {@code report}) entram conforme o orquestrador ganha cada parte.
 */
@Component
@Command(
        name = "fabrica",
        mixinStandardHelpOptions = true,
        version = "fabrica 0.1.0",
        description = "Recebe uma tarefa especificada e conduz o ciclo planejar, testar, construir e verificar "
                + "até entregar um PR para revisão humana.")
public class FabricaCommand implements Runnable {

    /** Sem subcomando, mostra a ajuda. */
    @Override
    public void run() {
        picocli.CommandLine.usage(this, System.out);
    }
}
