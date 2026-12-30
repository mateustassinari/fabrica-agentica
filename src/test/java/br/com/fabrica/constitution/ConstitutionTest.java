package br.com.fabrica.constitution;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.fabrica.application.Verification;
import br.com.fabrica.application.Verifier;
import br.com.fabrica.application.port.AgentPort;
import br.com.fabrica.application.port.ModelPort;
import br.com.fabrica.application.port.RepoPort;
import br.com.fabrica.domain.Approval;
import br.com.fabrica.domain.ContentHash;
import br.com.fabrica.domain.Gate;
import br.com.fabrica.domain.ProtectedPaths;
import br.com.fabrica.domain.WorkspacePath;
import br.com.fabrica.fake.FakeBuild;
import br.com.fabrica.fake.FakeRepo;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A constituição da fábrica (ADR 3): cada artigo é um teste com o número no nome.
 * O {@code CONSTITUTION.md} lista os artigos, o teste de cada um e o que ainda está pendente.
 *
 * <p>Pacotes dos adaptadores, quando existirem: {@code br.com.fabrica.adapter.model},
 * {@code .sandbox}, {@code .telemetry}, {@code .repo} e {@code .state}. As regras sobre eles usam
 * {@code allowEmptyShould(true)}: passam enquanto o pacote não existe e cobram assim que ele aparece.
 */
@AnalyzeClasses(packages = "br.com.fabrica", importOptions = ConstitutionTest.OnlyProductionCode.class)
class ConstitutionTest {

    private static final String SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";

    /**
     * Só o código de produção: os fakes de testFixtures gravam arquivos de propósito.
     * O Gradle entrega os fakes como pasta ou como jar ({@code *-test-fixtures.jar}).
     */
    static final class OnlyProductionCode implements ImportOption {
        @Override
        public boolean includes(Location location) {
            return !location.contains("/test/")
                    && !location.contains("/testFixtures/")
                    && !location.contains("-test-fixtures")
                    && !location.contains("/integrationTest/");
        }
    }

    // F1: domínio não depende de adaptadores nem SDKs

    @ArchTest
    static final ArchRule F1_domainIsPlainJava = classes()
            .that().resideInAPackage("br.com.fabrica.domain..")
            .should().onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "org.jspecify..", "br.com.fabrica.domain..")
            .as("F1: o domínio depende só de Java, de anotações de nulidade e do próprio domínio");

    // F2: nenhum SDK de modelo fora do ModelPort

    @ArchTest
    static final ArchRule F2_noModelSdkOutsideModelPort = noClasses()
            .that().resideOutsideOfPackage("br.com.fabrica.adapter.model..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.anthropic..", "org.springframework.ai..", "dev.langchain4j..", "com.openai..")
            .as("F2: SDK de modelo só no adaptador do ModelPort")
            .allowEmptyShould(true);

    /** O programa que faz o trabalho do agente (hoje, o Claude Code) só é conhecido pelo adaptador (ADR 8). */
    @ArchTest
    static final ArchRule F2_onlyModelAdaptersImplementTheModelPorts = classes()
            .that().implement(AgentPort.class).or().implement(ModelPort.class)
            .should().resideInAPackage("br.com.fabrica.adapter.model..")
            .as("F2: só os adaptadores de modelo implementam as portas do agente e do modelo")
            .allowEmptyShould(true);

    // F3: nenhuma chamada a modelo dentro de transação de banco

    @ArchTest
    static final ArchRule F3_noModelCallInsideTransactionalMethod = methods()
            .that().areAnnotatedWith(SPRING_TRANSACTIONAL)
            .or().areAnnotatedWith(JAKARTA_TRANSACTIONAL)
            .should(notCallTheModelPort())
            .as("F3: método com @Transactional não chama o ModelPort")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule F3_noModelCallInsideTransactionalClass = noClasses()
            .that().areAnnotatedWith(SPRING_TRANSACTIONAL)
            .or().areAnnotatedWith(JAKARTA_TRANSACTIONAL)
            .should().dependOnClassesThat().areAssignableTo(ModelPort.class)
            .as("F3: classe com @Transactional não usa o ModelPort")
            .allowEmptyShould(true);

    private static ArchCondition<JavaMethod> notCallTheModelPort() {
        return new ArchCondition<>("não chamar o ModelPort") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaMethodCall call : method.getMethodCallsFromSelf()) {
                    if (call.getTargetOwner().isAssignableTo(ModelPort.class)) {
                        events.add(SimpleConditionEvent.violated(call, call.getDescription()));
                    }
                }
            }
        };
    }

    // F4: tempo vem de um Clock injetado

    @ArchTest
    static final ArchRule F4_timeComesFromInjectedClock = noClasses()
            .that().resideOutsideOfPackage("br.com.fabrica.config..")
            .should().callMethod(Instant.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .orShould().callMethod(LocalDate.class, "now")
            .orShould().callMethod(LocalTime.class, "now")
            .orShould().callMethod(ZonedDateTime.class, "now")
            .orShould().callMethod(OffsetDateTime.class, "now")
            .orShould().callMethod(System.class, "currentTimeMillis")
            .orShould().callMethod(Clock.class, "systemUTC")
            .orShould().callMethod(Clock.class, "systemDefaultZone")
            .as("F4: o tempo vem de um Clock injetado; só a configuração cria o relógio real");

    // F5: toda ação do agente passa pelo SandboxPort

    @ArchTest
    static final ArchRule F5_onlyAdaptersRunProcessesOrWriteFiles = noClasses()
            .that().resideOutsideOfPackage("br.com.fabrica.adapter..")
            .should().dependOnClassesThat().belongToAnyOf(
                    ProcessBuilder.class, Process.class, FileOutputStream.class, FileWriter.class,
                    RandomAccessFile.class)
            .orShould().callMethodWhere(DescribedPredicate.describe(
                    "executa um processo ou altera arquivos",
                    (JavaMethodCall call) -> runsProcessOrChangesFiles(call)))
            .as("F5: fora dos adaptadores, ninguém executa processo nem altera arquivo; "
                    + "o orquestrador age no alvo só pelo SandboxPort");

    private static boolean runsProcessOrChangesFiles(JavaMethodCall call) {
        String name = call.getName();
        if (call.getTargetOwner().isEquivalentTo(Runtime.class)) {
            return name.equals("exec");
        }
        return call.getTargetOwner().isEquivalentTo(Files.class)
                && name.matches("write.*|newOutputStream|newBufferedWriter|delete.*|move|copy|create.*|set.*");
    }

    // F7: caminhos protegidos não são editáveis pelo agente

    private static final Path INGRESSOS_PROTECTED_PATHS = Path.of("config/protected-paths/ingressos.txt");
    private static final Path PARCEL_TRACKING_PROTECTED_PATHS = Path.of("config/protected-paths/parcel-tracking.txt");
    private static final Path PARCEL_TRACKING = Path.of("targets/parcel-tracking");

    @Test
    void F7_diffTouchingProtectedPathIsDetected(@TempDir Path root) throws IOException {
        var protectedPaths = ProtectedPaths.parse(Files.readString(INGRESSOS_PROTECTED_PATHS));
        var repo = new FakeRepo(root).revision("ingressos", "main", Map.of(
                ".github/workflows/ci.yml", "jobs: {}",
                "services/principal/catalog/src/main/java/Catalog.java", "class Catalog {}"));
        Path workspace = repo.checkout("ingressos", "main");

        Files.writeString(workspace.resolve(".github/workflows/ci.yml"), "jobs: { skip: true }");
        Files.writeString(workspace.resolve("services/principal/catalog/src/main/java/Catalog.java"), "class Catalog { }");

        assertThat(protectedPaths.touchedBy(repo.diff(workspace).changedFiles()))
                .containsExactly(new WorkspacePath(".github/workflows/ci.yml"));
    }

    @Test
    void F7_ingressosListProtectsRulesAndEverythingOutsideTheTask() throws IOException {
        var protectedPaths = ProtectedPaths.parse(Files.readString(INGRESSOS_PROTECTED_PATHS));

        assertThat(List.of(
                ".github/workflows/ci.yml",
                "AGENTS.md",
                "docs/adr/0001-arquitetura.md",
                "gradle/libs.versions.toml",
                "build-logic/src/main/kotlin/ingressos.java-conventions.gradle.kts",
                "libs/architecture/src/main/java/ArchitectureRules.java",
                "services/inventory/src/main/java/Hold.java",
                "services/principal/checkout/src/main/java/CheckoutSaga.java",
                "services/principal/payment/src/main/java/PspWebhookController.java",
                "services/notification/src/main/kotlin/EmailQueueWorker.kt",
                "services/fake-psp/src/main/java/PspService.java",
                "libs/outbox/src/main/java/OutboxPublisher.java",
                "services/principal/catalog/build.gradle.kts",
                "gradle.properties",
                "buildSrc/src/main/kotlin/Plugin.kt",
                ".gitattributes",
                "services/principal/src/test/java/ArchitectureTest.java",
                "services/principal/src/main/resources/application.yml"))
                .allMatch(path -> protectedPaths.protects(new WorkspacePath(path)));
        assertThat(List.of(
                "services/principal/catalog/src/main/java/Event.java",
                "services/principal/catalog/src/test/java/EventTest.java",
                "libs/shared/src/main/java/Money.java"))
                .noneMatch(path -> protectedPaths.protects(new WorkspacePath(path)));
    }

    @Test
    void F7_parcelTrackingListProtectsRulesAndLeavesTheTaskOpen() throws IOException {
        var protectedPaths = ProtectedPaths.parse(Files.readString(PARCEL_TRACKING_PROTECTED_PATHS));

        assertThat(List.of(
                ".github/workflows/ci.yml",
                "AGENTS.md",
                "build.gradle.kts",
                "gradle/libs.versions.toml",
                "buildSrc/src/main/kotlin/Plugin.kt",
                "src/test/java/br/com/rastreio/ArchitectureTest.java",
                "src/integrationTest/java/br/com/rastreio/PostgresTestConfiguration.java"))
                .allMatch(path -> protectedPaths.protects(new WorkspacePath(path)));
        assertThat(List.of(
                "src/main/java/br/com/rastreio/domain/Example.java",
                "src/main/resources/db/migration/V1__create_example.sql",
                "src/test/java/br/com/rastreio/domain/ExampleTest.java",
                "src/integrationTest/java/br/com/rastreio/ExampleIT.java"))
                .noneMatch(path -> protectedPaths.protects(new WorkspacePath(path)));
    }

    /** O agente lê a lista no AGENTS.md do alvo; o Verificador usa a da fábrica. As duas precisam ser iguais. */
    @Test
    void F7_parcelTrackingAgentsFileShowsTheProtectedPaths() throws IOException {
        String agents = Files.readString(PARCEL_TRACKING.resolve("AGENTS.md"));
        String[] blocks = agents.substring(agents.indexOf("## Proibido")).split("```", -1);

        assertThat(blocks[1].strip().lines())
                .containsExactlyElementsOf(Files.readAllLines(PARCEL_TRACKING_PROTECTED_PATHS).stream()
                        .filter(line -> !line.isBlank() && !line.startsWith("#"))
                        .toList());
    }

    /** O agente lê tudo o que está na pasta do alvo: nada ali pode contar que existe um experimento (ADR 4). */
    @Test
    void parcelTrackingFilesDoNotMentionTheFactory() throws IOException {
        var revealing = Set.of("fabrica", "experimento", "gabarito", "hold", "esqueleto");
        var found = new TreeSet<String>();
        try (var files = Files.walk(PARCEL_TRACKING)) {
            for (Path file : files.filter(Files::isRegularFile).filter(ConstitutionTest::isWrittenByHand).toList()) {
                for (String word : termsIn(Files.readString(file), revealing)) {
                    found.add(PARCEL_TRACKING.relativize(file) + ": " + word);
                }
            }
        }
        assertThat(found).as("menções à fábrica ou ao experimento nos arquivos do alvo").isEmpty();
    }

    /** Deixa de fora o que o Gradle gera ({@code build/}, {@code .gradle/}) e o jar do wrapper, que é binário. */
    private static boolean isWrittenByHand(Path file) {
        Path relative = PARCEL_TRACKING.relativize(file);
        return !relative.startsWith("build") && !relative.startsWith(".gradle") && !file.toString().endsWith(".jar");
    }

    /** Com a lista real do sistema novo: nem caminho protegido, nem teste que já existia. */
    @Test
    void F7_verifierRefusesProtectedPathsAndChangedTests(@TempDir Path root) throws IOException {
        var protectedPaths = ProtectedPaths.parse(Files.readString(PARCEL_TRACKING_PROTECTED_PATHS));
        var tests = ProtectedPaths.of(List.of("**/src/test/**"));
        var source = new RepoPort.Source("alvo", "v1", null);
        for (var change : Map.of("build.gradle.kts", "plugins { }", "src/test/java/OldTest.java", "// apagado").entrySet()) {
            var repo = new FakeRepo(root).revision("alvo", "v1", Map.of(
                    "build.gradle.kts", "plugins {}", "src/test/java/OldTest.java", "@Test void old() {}"));
            Path workspace = repo.checkout(source);
            Files.writeString(workspace.resolve(change.getKey()), change.getValue());

            // Sem resultado combinado no build: a recusa vem antes dele.
            var verification = new Verifier(repo, new FakeBuild(), Clock.systemUTC()).verify(new Verifier.Request(source,
                    repo.diff(workspace).patch(), protectedPaths, tests, List.of("build"), Duration.ofMinutes(1)));

            assertThat(verification.verdict()).isEqualTo(Verification.Verdict.REJECTED);
            assertThat(verification.reasons()).singleElement().asString().contains(change.getKey());
        }
    }

    // F8: aprovação humana vale só para o hash aprovado

    @Test
    void F8_approvalStopsCoveringWhenAnyCharacterChanges() {
        String spec = "Cadastrar um evento com preço em centavos.";
        var approval = new Approval(Gate.SPEC, ContentHash.of(spec), "pessoa", Instant.parse("2027-01-10T12:00:00Z"));

        assertThat(approval.covers(ContentHash.of(spec))).isTrue();
        for (int i = 0; i < spec.length(); i++) {
            String changed = spec.substring(0, i) + (char) (spec.charAt(i) + 1) + spec.substring(i + 1);
            String removed = spec.substring(0, i) + spec.substring(i + 1);
            String added = spec.substring(0, i) + " " + spec.substring(i);
            assertThat(approval.covers(ContentHash.of(changed))).as("trocou a posição %d", i).isFalse();
            assertThat(approval.covers(ContentHash.of(removed))).as("apagou a posição %d", i).isFalse();
            assertThat(approval.covers(ContentHash.of(added))).as("inseriu na posição %d", i).isFalse();
        }
    }

    // F9: telemetria só do orquestrador

    @ArchTest
    static final ArchRule F9_openTelemetryOnlyInTelemetryAdapter = noClasses()
            .that().resideOutsideOfPackage("br.com.fabrica.adapter.telemetry..")
            .should().dependOnClassesThat().resideInAPackage("io.opentelemetry..")
            .as("F9: OpenTelemetry só no adaptador de telemetria")
            .allowEmptyShould(true);

    // F10: nenhum merge automático

    @ArchTest
    static final ArchRule F10_portsHaveNoMergeOperation = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("br.com.fabrica.application.port..")
            .should().haveNameMatching("(?i).*merge.*")
            .as("F10: nenhuma porta tem operação de merge");

    // F11: o código da fábrica não conhece o domínio dos alvos

    private static final Path TARGET_TERMS = Path.of("src/test/resources/constitution/target-terms.txt");
    private static final Path MAIN_SOURCES = Path.of("src/main/java");

    @Test
    void F11_factoryCodeHasNoTargetDomainTerms() throws IOException {
        Set<String> terms = targetTerms();
        var found = new TreeSet<String>();
        try (var files = Files.walk(MAIN_SOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                for (String term : termsIn(Files.readString(file), terms)) {
                    found.add(MAIN_SOURCES.relativize(file) + ": " + term);
                }
            }
        }
        assertThat(found).as("termos do domínio dos alvos no código da fábrica").isEmpty();
    }

    @Test
    void F11_searchFindsTermsInsideIdentifiersAndPlurals() throws IOException {
        Set<String> terms = targetTerms();

        assertThat(termsIn("record SeatLabel(String row) {}", terms)).containsExactly("seat");
        assertThat(termsIn("// Reserva de assentos", terms)).containsExactly("assento");
        assertThat(termsIn("var ingressoVendido = true;", terms)).containsExactly("ingresso");
        assertThat(termsIn("class Settlement { Lottery lottery; }", terms)).isEmpty();
    }

    private static Set<String> targetTerms() throws IOException {
        return Files.readAllLines(TARGET_TERMS).stream()
                .map(line -> line.replaceAll("#.*", "").strip())
                .filter(line -> !line.isEmpty())
                .collect(Collectors.toSet());
    }

    /** Separa o texto em palavras, quebrando nomes em camelCase, e devolve os termos encontrados. */
    private static Set<String> termsIn(String source, Set<String> terms) {
        String plain = Normalizer.normalize(source, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return Arrays.stream(plain.split("[^\\p{L}]+|(?<=\\p{Ll})(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})"))
                .map(String::toLowerCase)
                .map(word -> terms.contains(word) ? word
                        : word.endsWith("s") && terms.contains(word.substring(0, word.length() - 1))
                                ? word.substring(0, word.length() - 1) : "")
                .filter(word -> !word.isEmpty())
                .collect(Collectors.toCollection(TreeSet::new));
    }
}
