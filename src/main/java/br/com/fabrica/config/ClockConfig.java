package br.com.fabrica.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** O único relógio real da fábrica (constituição, F4). O resto recebe este {@link Clock}; os testes usam um fixo. */
@Configuration(proxyBeanMethods = false)
class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
