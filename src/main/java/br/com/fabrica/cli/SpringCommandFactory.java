package br.com.fabrica.cli;

import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import picocli.CommandLine;

/**
 * Faz o picocli criar os comandos pelo Spring, para que subcomandos recebam dependências por
 * injeção. Classes que não são beans (opções auxiliares, conversores) caem na fábrica padrão.
 */
@Component
public class SpringCommandFactory implements CommandLine.IFactory {

    private final ApplicationContext context;

    public SpringCommandFactory(ApplicationContext context) {
        this.context = context;
    }

    @Override
    public <K> K create(Class<K> type) throws Exception {
        var bean = context.getBeanProvider(type).getIfAvailable();
        return bean != null ? bean : CommandLine.defaultFactory().create(type);
    }
}
