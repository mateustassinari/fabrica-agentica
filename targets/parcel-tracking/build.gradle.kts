import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    `jvm-test-suite`
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.errorprone)
}

group = "br.com.rastreio"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    // BOM do Spring Boot como plataforma nativa do Gradle: fixa a versão das bibliotecas
    // sem o plugin io.spring.dependency-management.
    implementation(platform(libs.spring.boot.bom))

    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.data.jpa)
    // Migrações do banco, em src/main/resources/db/migration.
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
    // Anotações de nulidade (@Nullable) usadas pelo NullAway.
    implementation(libs.jspecify)

    // Error Prone: checagens extras do compilador; NullAway é uma delas.
    errorprone(libs.errorprone.core)
    errorprone(libs.nullaway)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    testImplementation(libs.archunit.junit6)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Duas suítes de teste:
// - test: rápida, sem Docker nem Spring. Roda com `./gradlew test`.
// - integrationTest: com Spring e Testcontainers, em src/integrationTest. Roda no `./gradlew build`.
testing {
    suites {
        register<JvmTestSuite>("integrationTest") {
            dependencies {
                implementation(project())
                implementation(libs.spring.boot.starter.webmvc.test)
                implementation(libs.spring.boot.testcontainers)
                implementation(libs.testcontainers.postgresql)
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
    // Se os testes rápidos falharem, nem sobe container.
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
        // Nulidade checada na compilação: no código de br.com.rastreio, tudo é não nulo
        // por padrão, e o que pode ser nulo precisa de @Nullable. Erro, não aviso.
        check("NullAway", CheckSeverity.ERROR)
        option("NullAway:AnnotatedPackages", "br.com.rastreio")
        option("NullAway:JSpecifyMode", "true")
        // Entidades JPA têm construtor vazio obrigatório e campos preenchidos pelo Hibernate:
        // ficam fora da análise. O domínio, que é onde a nulidade importa, continua checado.
        option("NullAway:ExcludedClassAnnotations", "jakarta.persistence.Entity,jakarta.persistence.Embeddable")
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
}
