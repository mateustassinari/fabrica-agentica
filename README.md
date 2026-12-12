# Fábrica Agêntica

[![CI](https://github.com/mateustassinari/fabrica-agentica/actions/workflows/ci.yml/badge.svg)](https://github.com/mateustassinari/fabrica-agentica/actions/workflows/ci.yml)

Um orquestrador que recebe uma tarefa de desenvolvimento já especificada e, num ciclo com verificação automática, entrega um pull request pronto para revisão humana. Os papéis são separados em agentes (Planner, Tester, Builder, Fixer), conduzidos por uma máquina de estados em código, dentro de um sandbox e com aprovação humana nos pontos de decisão.

> **Status:** fundação. Decisões iniciais, linha de comando, portas com fakes, constituição como testes e CI.

## A pergunta

Em que condições separar o trabalho em vários agentes com papéis distintos supera **um único agente com verificação automática**, e a que custo em tokens, tempo e complexidade?

A Fábrica responde com um experimento: as mesmas tarefas, nos dois jeitos de trabalhar, em dois tipos de repositório (um sistema começando do zero e um sistema que já existe).

## Como uma tarefa anda

```
pedido → Planner (spec, plano e tarefas) → você aprova → Tester (testes de aceite, parte deles escondidos)
       → Builder (código, no sandbox) → Verificador ─┬─ verde ─▶ PR para você revisar
                                                    └─ falhou ▶ Fixer ─▶ Verificador
                                                       (após N falhas ou fim do orçamento: escala para você)
```

- **O Verificador não é IA:** roda build, testes, regras de arquitetura e análise de segurança, e decide sozinho se está verde.
- **O Tester só vê a spec,** nunca o código; parte dos testes que ele escreve fica escondida do Builder e do Fixer, para pegar solução que só decorou a prova.
- **Nada é integrado sozinho:** a Fábrica nunca faz merge.

## Regras que nunca quebram

A constituição da fábrica é uma lista curta de regras, cada uma verificada por um mecanismo (teste, permissão ou configuração), e não por instrução no prompt: o sandbox não tem rede nem credenciais, o agente não edita os testes que o avaliam, a aprovação humana vale só para a versão exata aprovada, e assim por diante. A lista, o teste de cada regra e o que ainda está pendente ficam em [`CONSTITUTION.md`](CONSTITUTION.md); a decisão, no [ADR 3](docs/adr/0003-constituicao.md).

## Como rodar

Precisa de JDK 25 (se a máquina não tiver, o Gradle baixa).

| Comando | O que faz |
| --- | --- |
| `./gradlew test` | Testes rápidos |
| `./gradlew build` | Tudo: testes rápidos, testes de integração e o jar |
| `java -jar build/libs/fabrica-agentica.jar --help` | Mostra os comandos da fábrica |

O mesmo `./gradlew build` roda no GitHub Actions a cada push na `main` e a cada pull request.

## Documentação

- [`docs/adr/`](docs/adr/): decisões de arquitetura.
