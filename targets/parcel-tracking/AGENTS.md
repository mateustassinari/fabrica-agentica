# Instruções para agentes

Sistema de envio e rastreio de encomendas, em Java 25 e Spring Boot 4.2, com Postgres.

## Como rodar

| Comando | O que faz | Precisa de |
| --- | --- | --- |
| `./gradlew test` | Testes rápidos e regras de arquitetura, sem Spring nem Docker | JDK 25 (o Gradle baixa, se faltar) |
| `./gradlew build` | Tudo: testes rápidos, de integração (Testcontainers) e o jar | Docker |
| `docker compose up -d` e `./gradlew bootRun` | Sobe o banco e a aplicação na porta 8080 | Docker |

**Pronto quando `./gradlew build` passa.** O build falha com regra de arquitetura quebrada, erro do Error Prone ou possível `NullPointerException` (NullAway).

## Onde fica cada coisa

```
src/main/java/br/com/rastreio/
  domain/         modelo e regras de negócio, em Java puro
  application/    casos de uso e portas
  adapter/        web e banco
  config/         montagem com Spring
src/main/resources/db/migration/   migrações do Flyway (V1__descricao.sql)
src/test/                          testes rápidos
src/integrationTest/               testes com Spring e Postgres
```

As pastas `domain`, `application`, `adapter` e `db/migration` são criadas quando o primeiro arquivo delas existir.

## Convenções

- **Camadas:** `domain` não conhece Spring nem JPA; `application` não conhece `adapter` nem `config`.
- **Tempo:** sempre de um `Clock` injetado (`Instant.now(clock)`), nunca do relógio do sistema.
- **Nulidade:** tudo é não nulo por padrão; o que pode ser nulo leva `@Nullable` (JSpecify).
- **Banco:** o Flyway cria as tabelas; o Hibernate só confere.
- **Idioma:** identificadores em inglês, inclusive nomes de testes; comentários, Javadoc e mensagens em português do Brasil.
- **Testes:** os de integração terminam em `IT` e usam a anotação `@IntegrationTest`.

## Proibido

- Alterar um teste que já existe para fazê-lo passar.
- Acrescentar dependência.
- Criar, ler ou gravar segredos (`.env`, `*.pem`, credenciais).
- Mexer nestes caminhos:

```
.github/**
.claude/**
AGENTS.md
CLAUDE.md
gradle/**
gradlew
gradlew.bat
gradle.properties
settings.gradle.kts
build.gradle.kts
buildSrc/**
.gitattributes
compose.yaml
src/test/java/br/com/rastreio/ArchitectureTest.java
src/integrationTest/java/br/com/rastreio/IntegrationTest.java
src/integrationTest/java/br/com/rastreio/PostgresTestConfiguration.java
```
