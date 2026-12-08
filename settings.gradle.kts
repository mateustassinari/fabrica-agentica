plugins {
    // Baixa o JDK da toolchain (Java 25) quando a máquina não tem.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    // Repositórios só aqui: nenhum projeto declara os seus.
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "fabrica-agentica"
