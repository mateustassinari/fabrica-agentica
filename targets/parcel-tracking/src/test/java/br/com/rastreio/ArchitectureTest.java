package br.com.rastreio;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;

/**
 * Regras de arquitetura, checadas a cada build. Convenção de pacotes (arquitetura hexagonal):
 *
 * <ul>
 *   <li>{@code domain}: modelo e regras de negócio, em Java puro;
 *   <li>{@code application}: casos de uso e portas;
 *   <li>{@code adapter}: a borda (web, banco);
 *   <li>{@code config}: a montagem com Spring.
 * </ul>
 *
 * <p>Regras com {@code allowEmptyShould(true)} passam enquanto o pacote ainda não existe.
 */
@AnalyzeClasses(packages = "br.com.rastreio", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** As regras de negócio são testadas sem subir nada e não mudam quando o framework muda. */
    @ArchTest
    static final ArchRule DOMAIN_IS_PLAIN_JAVA = classes()
            .that().resideInAPackage("..domain..")
            .should().onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "org.jspecify..", "..domain..")
            .as("o domínio depende só de Java, de anotações de nulidade e do próprio domínio")
            .allowEmptyShould(true);

    /** Os casos de uso falam com a borda só por portas. */
    @ArchTest
    static final ArchRule APPLICATION_DOES_NOT_KNOW_ADAPTERS = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("..adapter..", "..config..")
            .as("a aplicação não depende de adaptadores nem da configuração")
            .allowEmptyShould(true);

    /** Datas e prazos são testados com um relógio falso. Só a configuração cria o relógio real. */
    @ArchTest
    static final ArchRule TIME_COMES_FROM_INJECTED_CLOCK = noClasses()
            .that().resideOutsideOfPackage("..config..")
            .should().callMethod(Instant.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .orShould().callMethod(LocalDate.class, "now")
            .orShould().callMethod(LocalTime.class, "now")
            .orShould().callMethod(ZonedDateTime.class, "now")
            .orShould().callMethod(OffsetDateTime.class, "now")
            .orShould().callMethod(System.class, "currentTimeMillis")
            .orShould().callMethod(Clock.class, "systemUTC")
            .orShould().callMethod(Clock.class, "systemDefaultZone")
            .as("o tempo vem de um Clock injetado (now(clock)), não do relógio do sistema")
            .allowEmptyShould(true);
}
