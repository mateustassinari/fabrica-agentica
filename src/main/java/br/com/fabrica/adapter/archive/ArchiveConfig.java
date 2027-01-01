package br.com.fabrica.adapter.archive;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration(proxyBeanMethods = false)
class ArchiveConfig {

    @Bean
    @Lazy
    FileTrialArchive trialArchive(@Value("${fabrica.trials.dir}") Path root) {
        return new FileTrialArchive(root);
    }

    @Bean
    @Lazy
    FileRoundArchive roundArchive(@Value("${fabrica.rounds.dir}") Path root) {
        return new FileRoundArchive(root);
    }

    @Bean
    @Lazy
    FileSpecArchive specArchive(@Value("${fabrica.specs.dir}") Path root) {
        return new FileSpecArchive(root);
    }
}
