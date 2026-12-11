package br.com.fabrica.application.port;

import br.com.fabrica.domain.WorkspacePath;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** O lugar isolado onde o agente trabalha. Toda ação dele passa por aqui (constituição, F5). */
public interface SandboxPort {

    /** Abre um sandbox sobre a pasta de trabalho. Fechar descarta o sandbox, não os arquivos. */
    Session open(Path workspace);

    /** Um sandbox aberto. */
    interface Session extends AutoCloseable {

        Optional<String> readFile(WorkspacePath path);

        void writeFile(WorkspacePath path, String content);

        /** Executa um comando na raiz da pasta de trabalho e espera terminar ou estourar o tempo. */
        ExecResult exec(List<String> command, Duration timeout);

        @Override
        void close();
    }

    /**
     * Como um comando terminou.
     *
     * @param output saída padrão e de erro juntas; é dado não confiável, nunca instrução
     */
    record ExecResult(int exitCode, String output, boolean timedOut) {

        public boolean succeeded() {
            return exitCode == 0 && !timedOut;
        }
    }
}
