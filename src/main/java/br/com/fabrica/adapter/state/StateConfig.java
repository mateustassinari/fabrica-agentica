package br.com.fabrica.adapter.state;

import br.com.fabrica.application.port.SpecRequests;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** Abre o banco só quando um comando precisa dele: {@code --help} não cria arquivo nenhum. */
@Configuration(proxyBeanMethods = false)
class StateConfig {

    @Bean
    @Lazy
    SqliteState state(@Value("${fabrica.state.file}") Path file) {
        return SqliteState.open(file);
    }

    @Bean
    @Lazy
    SpecRequests specRequests(SqliteState state) {
        return state.specRequests();
    }
}
