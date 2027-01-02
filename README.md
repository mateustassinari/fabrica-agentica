# Fábrica Agêntica

[![CI](https://github.com/mateustassinari/fabrica-agentica/actions/workflows/ci.yml/badge.svg)](https://github.com/mateustassinari/fabrica-agentica/actions/workflows/ci.yml)

Um orquestrador que recebe uma tarefa de desenvolvimento já especificada e, num ciclo com verificação automática, entrega um pull request pronto para revisão humana. Os papéis são separados em agentes (Planner, Tester, Builder, Fixer), conduzidos por uma máquina de estados em código, dentro de um sandbox e com aprovação humana nos pontos de decisão.

> **Status:** fundação. Decisões iniciais, linha de comando, portas com fakes, constituição como testes, CI, a base do sistema novo do experimento, as regras da máquina de estados, o estado salvo em SQLite, um agente sozinho que implementa uma spec com verificação automática, o Verificador, a rodada com testes escondidos e o Planner, o primeiro dos papéis separados.

## A pergunta

Em que condições separar o trabalho em vários agentes com papéis distintos supera **um único agente com verificação automática**, e a que custo em tokens, tempo e complexidade?

A Fábrica responde com um experimento: as mesmas tarefas, nos dois jeitos de trabalhar, em dois tipos de repositório (um sistema começando do zero e um sistema que já existe). As regras foram escritas antes da primeira rodada e estão em [`docs/experiment/rules.md`](docs/experiment/rules.md).

**Até agora:** o agente sozinho acertou as 30 tentativas, 5 em cada uma das 6 tarefas. A equipe de agentes ainda não fez a prova. Os números estão em [`docs/experiment/results.md`](docs/experiment/results.md).

## Como uma tarefa anda

```
pedido → Planner (spec, plano e tarefas) → você aprova → Tester (testes de aceite, parte deles escondidos)
       → Builder (código, no sandbox) → Verificador ─┬─ verde ─▶ PR para você revisar
                                                    └─ falhou ▶ Fixer ─▶ Verificador
                                                       (após N falhas ou fim do orçamento: escala para você)
```

- **O Verificador não é IA:** roda build, testes e regras de arquitetura em uma cópia limpa, e decide sozinho se está verde. A análise de segurança ainda vai entrar nele.
- **O Tester só vê a spec,** nunca o código; parte dos testes que ele escreve fica escondida do Builder e do Fixer, para pegar solução que só decorou a prova.
- **Nada é integrado sozinho:** a Fábrica nunca faz merge.

## Regras que nunca quebram

A constituição da fábrica é uma lista curta de regras, cada uma verificada por um mecanismo (teste, permissão ou configuração), e não por instrução no prompt: o sandbox não tem rede nem credenciais, o agente não edita os testes que o avaliam, a aprovação humana vale só para a versão exata aprovada, e assim por diante. A lista, o teste de cada regra e o que ainda está pendente ficam em [`CONSTITUTION.md`](CONSTITUTION.md); a decisão, no [ADR 3](docs/adr/0003-constituicao.md).

## Os dois alvos

| Alvo | O que é | Onde fica |
| --- | --- | --- |
| **Rastreio** | Sistema novo, de envio e rastreio de encomendas. Hoje só a base: build, regras de arquitetura e a aplicação vazia | [`targets/parcel-tracking`](targets/parcel-tracking) |
| **Catálogo** | Módulo de um sistema que já existe | Repositório [`ingressos`](https://github.com/mateustassinari/ingressos) |

Os dois usam a mesma tecnologia, e o agente recebe uma cópia do alvo sem histórico. O porquê está no [ADR 4](docs/adr/0004-dois-alvos-e-copia-isolada.md).

## Como rodar

Precisa de JDK 25 (se a máquina não tiver, o Gradle baixa).

| Comando | O que faz |
| --- | --- |
| `./gradlew test` | Testes rápidos |
| `./gradlew build` | Tudo: testes rápidos, testes de integração e o jar |
| `java -jar build/libs/fabrica-agentica.jar --help` | Mostra os comandos da fábrica |

O Rastreio tem build próprio: entre em `targets/parcel-tracking` e rode `./gradlew build` (precisa de Docker).

O mesmo `./gradlew build` roda no GitHub Actions a cada push na `main` e a cada pull request.

### Uma execução gravada, sem conta

Em [`examples/trials/get-version`](examples/trials/get-version) está uma tentativa real: o Builder criou um endpoint `GET /version` no Rastreio. O registro traz a conversa inteira do agente, os passos, os tokens, o custo e o diff, sem dados de quem rodou. Este comando repete a tentativa sem chamar a IA: a cópia do alvo, o diff e os caminhos protegidos rodam de verdade, e só o agente é a gravação.

```bash
java -jar build/libs/fabrica-agentica.jar try --replay examples/trials/get-version \
  --protected config/protected-paths/parcel-tracking.txt
```

### Uma tentativa com o agente

`fabrica try` copia o alvo, pede uma tarefa ao Builder uma vez e mostra o que mudou e quanto custou. Ainda sem spec aprovada, Verificador ou correção: serve para ver as peças funcionando. O agente é o Claude Code ([ADR 8](docs/adr/0008-ia-pelo-claude-code.md)), na versão fixada em `application.yml`.

Antes da primeira vez, faça login com uma pasta de configuração só da Fábrica, para o agente não ler a sua configuração nem a sua memória:

```bash
CLAUDE_CONFIG_DIR=~/.fabrica/claude claude
```

Com uma chave da API em `ANTHROPIC_API_KEY`, o login não é necessário, e o uso é cobrado por token.

```bash
java -jar build/libs/fabrica-agentica.jar try --revision r1-start --directory targets/parcel-tracking \
  --protected config/protected-paths/parcel-tracking.txt \
  --task 'Crie um endpoint GET /version que responde 200 com o JSON {"version": "0.0.1"}. Inclua um teste que confira a resposta.'
```

A cópia fica em `~/.fabrica/workspaces`, e o registro (resposta, passos, tokens, custo, diff e a conversa do agente), em `~/.fabrica/trials`. Com `--export <pasta>`, uma cópia do registro sem dados pessoais é gravada para publicar.

### Do pedido à spec

`fabrica spec` transforma um pedido de uma frase em uma spec aprovada por você ([ADR 14](docs/adr/0014-planner-pergunta-antes-da-spec.md)). O Planner lê o projeto, faz até 5 perguntas no terminal e, se as respostas abrirem outra dúvida, mais 3 ([ADR 16](docs/adr/0016-segunda-rodada-de-perguntas.md)). Depois, escreve as regras. Quem não souber responder aperta Enter, e vale a sugestão. Com `/fim`, ele para de perguntar e escreve a spec; com `/mais`, no fim das perguntas, faz outra rodada.

```bash
java -jar build/libs/fabrica-agentica.jar spec --target config/targets/parcel-tracking.properties \
  --revision r1-start "quero cadastrar transportadoras parceiras"
```

Cada regra diz de onde veio, e o comando lista as suposições para você conferir:

```
- **R-01** QUANDO uma transportadora é cadastrada com nome e CNPJ válidos, O SISTEMA DEVE gravá-la... *(pedido, resposta 1)*
- **R-07** SE já existe uma transportadora com o mesmo CNPJ, ENTÃO O SISTEMA DEVE recusar o cadastro... *(suposição 2)*
```

No fim, você aprova, recusa com um motivo ou deixa para depois. Antes de aprovar, pode corrigir o arquivo à mão: a aprovação vale para o texto exato que estiver nele. Se recusar, o Planner reescreve a partir do texto atual.

Você pode parar em qualquer pergunta e continuar outro dia ([ADR 15](docs/adr/0015-spec-aprovada-antes-do-plano.md)):

```bash
java -jar build/libs/fabrica-agentica.jar runs
java -jar build/libs/fabrica-agentica.jar resume
```

O Planner só lê: não altera o projeto nem roda comandos. A spec e as respostas ficam em `~/.fabrica/specs`. A spec aprovada serve para o `fabrica solo`.

### Um agente sozinho, com verificação automática

`fabrica solo` entrega uma spec a um agente e só o deixa terminar com os testes verdes ([ADR 10](docs/adr/0010-agente-sozinho.md)). Quando ele tenta terminar, os testes rápidos rodam e, se falharem, ele volta com o erro, até 3 vezes. É o lado do experimento sem papéis separados.

```bash
java -jar build/libs/fabrica-agentica.jar solo --target config/targets/parcel-tracking.properties \
  --revision r1-start --spec minha-spec.md
```

O arquivo em [`config/targets`](config/targets) diz, para cada alvo, o que testar, quais comandos o agente pode rodar, quais caminhos não pode alterar e qual é o build completo. As ferramentas de arquivo do agente só alcançam a cópia do alvo. O código que ele escreve ainda roda sem isolamento.

### O Verificador

Quando o agente termina, o Verificador monta a entrega em uma cópia limpa do alvo e roda o build completo, com os testes de integração (precisa de Docker). Ele recusa a entrega que altera um caminho protegido ou muda um teste que já existia ([ADR 11](docs/adr/0011-verificador.md)). O comando termina com 0 se aprovado, 1 se reprovado e 3 se não deu para verificar, como quando o Docker não responde.

Para conferir de novo um trabalho guardado, sem chamar a IA:

```bash
java -jar build/libs/fabrica-agentica.jar verify --target config/targets/parcel-tracking.properties \
  --trial ~/.fabrica/trials/<id>
```

### Rodadas e placar

`fabrica round` repete uma tarefa, sempre do zero, e dá uma nota para cada tentativa ([ADR 12](docs/adr/0012-rodada-e-testes-escondidos.md)). Ela acerta quando o Verificador aprova e todos os testes escondidos passam. O agente não recebe esses testes. Se a rodada parar no meio, o mesmo comando continua. `fabrica score` mostra o placar de todas as rodadas.

```bash
java -jar build/libs/fabrica-agentica.jar round --target config/targets/parcel-tracking.properties \
  --task minha-tarefa/task.properties --times 3
```

A tarefa é uma pasta com a spec, os testes escondidos e um arquivo assim:

```properties
name=T1
revision=r1-start
spec=spec.md
# Pastas copiadas por cima do alvo, com os mesmos caminhos dele.
hidden-files=holdout
hidden-command=./gradlew integrationTest --tests *HoldoutIT --no-build-cache --no-daemon
hidden-cases=12
```

As tarefas do experimento ficam fora deste repositório até ele terminar.

## Documentação

- [`docs/adr/`](docs/adr/): decisões de arquitetura.
- [`docs/experiment/rules.md`](docs/experiment/rules.md): regras do experimento.
- [`docs/experiment/results.md`](docs/experiment/results.md): resultados até agora.
