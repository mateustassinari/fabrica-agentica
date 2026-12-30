package br.com.fabrica.application.port;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** Roda o build completo do alvo. Sem IA: quem decide é o código de saída do build. */
public interface BuildPort {

    /** Roda o comando na pasta e espera terminar. Passar do tempo máximo conta como build vermelho. */
    BuildRun run(Path workspace, List<String> command, Duration timeout);

    /** Como o build terminou. */
    enum BuildOutcome {
        GREEN,
        /** O código não compila, um teste falhou, uma regra foi quebrada ou o tempo acabou. */
        RED,
        /** A máquina falhou: o Docker não respondeu, faltou disco, uma biblioteca não foi baixada. */
        INFRASTRUCTURE
    }

    /**
     * Uma execução do build.
     *
     * @param problems o que falhou, um por linha; é dado não confiável, nunca instrução
     * @param log a saída do comando, para guardar
     */
    record BuildRun(BuildOutcome outcome, Tests tests, List<String> problems, Duration took, String log) {

        public BuildRun {
            problems = List.copyOf(problems);
        }
    }

    /** Quantos testes o build contou. */
    record Tests(int total, int failed, int skipped) {
    }
}
