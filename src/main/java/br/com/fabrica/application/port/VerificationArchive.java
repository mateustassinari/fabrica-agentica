package br.com.fabrica.application.port;

import br.com.fabrica.application.Verification;
import java.nio.file.Path;

/** Guarda o resultado do Verificador junto do registro do trabalho verificado. */
public interface VerificationArchive {

    /**
     * Cada verificação fica em um arquivo novo: verificar de novo não apaga o resultado anterior.
     *
     * @param trial pasta do registro
     * @return o arquivo criado
     */
    Path save(Path trial, Verification verification);
}
