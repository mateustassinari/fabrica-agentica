package br.com.fabrica.adapter.archive;

import br.com.fabrica.application.port.TrialArchive;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration(proxyBeanMethods = false)
class ArchiveConfig {

    @Bean
    @Lazy
    TrialArchive trialArchive(@Value("${fabrica.trials.dir}") Path root) {
        return new FileTrialArchive(root);
    }
}
