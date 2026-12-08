# ADR 1: Orquestrador em Java 25, com Spring Boot sem web e linha de comando

**Status:** Aceita em 8/12/2026

## Contexto

A Fábrica recebe uma tarefa já especificada e, num ciclo com verificação automática, produz um PR para revisão humana. O orquestrador é o programa que conduz esse ciclo: chama os papéis (Planner, Tester, Builder, Fixer), roda o Verificador, guarda o estado e para quando deve parar.

Características que pesam na escolha:

- **Os repositórios alvo são Java 25 com Gradle.** O Verificador roda build, testes, ArchUnit e mutation testing desses alvos.
- **As regras da Fábrica são verificadas por teste** (ADR 3), boa parte com ArchUnit, que só existe para a JVM.
- **O ecossistema de agentes é mais forte em Python e TypeScript.** Em Java, o acesso ao modelo é pelo Spring AI ou pela API HTTP.
- **O modelo fica atrás de uma porta** (`ModelPort`): a linguagem do orquestrador não precisa ser a do SDK do modelo.
- **O orquestrador não é um servidor.** Roda uma execução por vez, num processo, com estado em SQLite, comandado pela linha de comando.

## Decisão

**O orquestrador é escrito em Java 25, sobre Spring Boot sem servidor web, com os comandos em picocli.**

- **Domínio em Java puro.** A máquina de estados, a política de orçamento e a detecção de oscilação não dependem de Spring nem de SDKs.
- **Spring Boot faz a montagem:** injeção, configuração, OpenTelemetry e testes de integração. Sem servidor web; a aplicação sobe, executa o comando e termina.
- **Spring AI só dentro do adaptador do `ModelPort`.** Nenhuma outra parte do código conhece o SDK do modelo.
- **Comandos com picocli:** `run`, `approve`, `resume` e `report`, com ajuda e validação de argumentos.
- **Build com Gradle (Kotlin DSL) num `build.gradle.kts` só,** com catálogo de versões, toolchain Java 25 e NullAway. Sem plugins de convenção: com um projeto só, não há configuração a compartilhar entre módulos.

## Alternativas consideradas

**Python.** Maior ecossistema de agentes e de avaliação, e prototipação mais rápida. Mas as regras de arquitetura perderiam o ArchUnit, e o projeto ficaria numa stack diferente da dos alvos que ele precisa construir e verificar.

**TypeScript.** O SDK de agentes e a linha de comando headless do Claude são nativos dele. Mesmos problemas do Python: sem ArchUnit e outra stack.

**Java puro, sem Spring.** Início instantâneo e o mínimo de dependências. Mas o Spring AI exige o contexto do Spring, e injeção, configuração e integração com OpenTelemetry e Testcontainers teriam de ser feitas à mão.

**Spring Shell.** Modo interativo com histórico. O uso, porém, é por comandos isolados, não por sessão interativa; picocli é mais leve e é o padrão para linha de comando em Java.

## Consequências

Positivas:

- As regras de arquitetura são verificadas pelo mesmo mecanismo usado nos alvos.
- O orquestrador entende por dentro as ferramentas que o Verificador roda.
- Trocar de provedor de modelo é trocar um adaptador.

Negativas e limites aceitos:

- **Menos exemplos de agentes em Java.** Parte do que existe pronto em Python é escrita aqui.
- **O Spring AI ainda muda bastante entre versões.** Ficar restrito a um adaptador limita o impacto de cada mudança.
- **A inicialização do Spring** leva um ou dois segundos, irrelevante perto de execuções que duram minutos.
