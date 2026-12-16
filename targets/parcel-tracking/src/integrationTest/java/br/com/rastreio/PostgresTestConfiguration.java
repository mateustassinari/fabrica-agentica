package br.com.rastreio;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Sobe um Postgres para o teste e liga a aplicação a ele. {@code @ServiceConnection} troca a URL,
 * o usuário e a senha do datasource pelos do container.
 */
@TestConfiguration(proxyBeanMethods = false)
class PostgresTestConfiguration {

    /** Mesma imagem do compose.yaml. */
    private static final String IMAGE = "postgres:18.7-alpine";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(IMAGE);
    }
}
