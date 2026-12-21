// Um projeto só (ADR 1): a fábrica é um processo único. A separação entre domínio, aplicação e
// adaptadores é garantida por regras de arquitetura, e a configuração de build fica toda aqui.

import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    `jvm-test-suite`
    // Fakes das portas e testes de contrato em src/testFixtures, usados pelas duas suítes.
    `java-test-fixtures`
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.errorprone)
}

group = "br.com.fabrica"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    // BOM do Spring Boot como plataforma nativa do Gradle: fixa a versão das bibliotecas
    // sem o plugin io.spring.dependency-management.
    implementation(platform(libs.spring.boot.bom))

    implementation(libs.spring.boot.starter)
    // Comandos de linha de comando (run, approve, resume, report).
    implementation(libs.picocli)
    // Estado das execuções em SQLite (ADR 7): driver, consultas e migrações.
    implementation(libs.sqlite.jdbc)
    implementation(libs.spring.jdbc)
    implementation(libs.flyway.core)
    // Leitura da saída em JSON do Claude Code (ADR 8). Já vinha com o Flyway; declarado por ser usado direto.
    implementation(libs.jackson.databind)
    // Anotações de nulidade (@Nullable) usadas pelo NullAway.
    implementation(libs.jspecify)

    // Error Prone: checagens extras do compilador; NullAway é uma delas.
    errorprone(libs.errorprone.core)
    errorprone(libs.nullaway)

    testFixturesImplementation(platform(libs.spring.boot.bom))
    testFixturesImplementation(libs.jspecify)
    testFixturesImplementation(libs.junit.jupiter)
    testFixturesImplementation(libs.assertj.core)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    // Regras de arquitetura da constituição (F1 a F5, F9, F10).
    testImplementation(libs.archunit.junit6)
    // Testes com sequências aleatórias, para a máquina de estados (ADR 6).
    testImplementation(libs.jetcheck)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Duas suítes de teste:
// - test: rápida, sem Docker nem Spring. Roda com `./gradlew test`.
// - integrationTest: com Spring e containers, em src/integrationTest. Roda no `./gradlew build`.
testing {
    suites {
        register<JvmTestSuite>("integrationTest") {
            dependencies {
                implementation(project())
            }
        }
    }
}

// A suíte de integração herda tudo o que os testes rápidos usam (JUnit, AssertJ, BOM, dependências do código).
configurations.named("integrationTestImplementation") {
    extendsFrom(configurations.testImplementation.get())
}
configurations.named("integrationTestRuntimeOnly") {
    extendsFrom(configurations.testRuntimeOnly.get())
}

tasks.named<Test>("integrationTest") {
    // Se os testes rápidos falharem, a suíte lenta nem começa.
    shouldRunAfter(tasks.test)
}

tasks.named("check") {
    dependsOn(tasks.named("integrationTest"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // Nomes dos parâmetros no bytecode: o Spring usa para ligar parâmetros sem anotação.
    options.compilerArgs.add("-parameters")

    options.errorprone {
        disableWarningsInGeneratedCode = true
        // Nulidade checada na compilação: no código de br.com.fabrica, tudo é não nulo
        // por padrão, e o que pode ser nulo precisa de @Nullable. Erro, não aviso.
        check("NullAway", CheckSeverity.ERROR)
        option("NullAway:AnnotatedPackages", "br.com.fabrica")
        option("NullAway:JSpecifyMode", "true")
    }
}

// Nos testes, NullAway desligado: testes passam null de propósito para provar validações.
tasks.withType<JavaCompile>().matching { it.name != "compileJava" }.configureEach {
    options.errorprone.check("NullAway", CheckSeverity.OFF)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Cada JVM de teste com heap limitado: a máquina tem pouca RAM.
    maxHeapSize = "512m"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

tasks.bootJar {
    manifest {
        // O driver do SQLite carrega código nativo. Sem isto, o Java avisa a cada comando, e uma versão
        // futura vai bloquear.
        attributes("Enable-Native-Access" to "ALL-UNNAMED")
    }
}

tasks.test {
    // A constituição e o teste das gravações leem estes arquivos direto do disco. Sem declarar aqui, o Gradle daria o teste como
    // já feito quando só um deles mudasse.
    inputs.dir("config").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("examples").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/main/java").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("targets") { exclude("*/build/**", "*/.gradle/**") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
