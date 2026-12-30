package br.com.fabrica.adapter.gradle;

import br.com.fabrica.application.port.BuildPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class GradleConfig {

    @Bean
    BuildPort build() {
        return new GradleBuild();
    }
}
