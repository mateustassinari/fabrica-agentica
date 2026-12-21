package br.com.fabrica.adapter.model;

import br.com.fabrica.application.port.AgentPort;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** O agente só é montado quando um comando precisa dele: {@code --help} não procura o Claude Code. */
@Configuration(proxyBeanMethods = false)
class AgentConfig {

    @Bean
    @Lazy
    AgentPort agent(
            @Value("${fabrica.agent.executable}") String executable,
            @Value("${fabrica.agent.config-dir}") Path configDirectory,
            @Value("${fabrica.agent.version}") String version,
            @Value("${fabrica.agent.api-key:}") String apiKey) {
        return new ClaudeCodeAgent(new ClaudeCodeAgent.Settings(executable, configDirectory, version,
                apiKey.isBlank() ? null : apiKey));
    }
}
