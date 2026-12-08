package br.com.fabrica;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** A aplicação inteira sobe e executa o comando pelo Spring, como no uso real. */
@SpringBootTest(args = "--version")
class FabricaApplicationIT {

    @Autowired
    private FabricaApplication application;

    @Test
    void runsCommandThroughSpringAndExitsWithItsCode() {
        assertThat(application.getExitCode()).isZero();
    }
}
