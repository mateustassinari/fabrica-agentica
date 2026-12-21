package br.com.fabrica.adapter.repo;

import br.com.fabrica.application.port.RepoPort;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** As cópias ficam fora de qualquer repositório, como o banco do estado. */
@Configuration(proxyBeanMethods = false)
class RepoConfig {

    @Bean
    @Lazy
    RepoPort repo(@Value("${fabrica.workspaces.dir}") Path root) {
        return new GitWorkspaces(root);
    }
}
