# Regras do experimento

Escritas em 30/12/2026, **antes da primeira rodada**. Nada aqui muda depois de ver um resultado. Se algo precisar mudar, a mudança e o motivo entram no fim deste arquivo, e o texto original fica.

## A pergunta

Uma equipe de agentes com papéis separados resolve mais tarefas do que um agente sozinho com verificação automática? A que custo?

## Como cada lado é avaliado

- **Mesmas 6 tarefas para os dois lados,** 3 em um sistema novo (Rastreio) e 3 em um sistema que já existe (Catálogo).
- **5 tentativas por tarefa,** sempre do zero: 30 para cada lado.
- **Uma tentativa acerta** quando o Verificador aprova e todos os testes escondidos passam ([ADR 12](../adr/0012-rodada-e-testes-escondidos.md)).
- **Falha da máquina ou limite de uso da conta não conta,** e a tentativa é refeita. O número de refeitas é publicado.

| Tarefa | Alvo | Commit de partida | Testes escondidos |
| --- | --- | --- | --- |
| R1 | Rastreio | `161c3ce` | 118 |
| R2 | Rastreio | `11ab78e` | 179 |
| R3 | Rastreio | `21aa258` | 241 |
| C1 | Catálogo | `652fc2d` | 7 |
| C2 | Catálogo | `652fc2d` | 22 |
| C3 | Catálogo | `652fc2d` | 23 |

Os commits de partida da R2 e da R3 trazem a solução de referência da tarefa anterior, por isso só serão publicados no fim. Os testes da R2 incluem os da R1, e os da R3 incluem os da R1 e da R2: uma tarefa nova não pode quebrar o que já funcionava.

## Quem ganha

1. **Acerta mais** o lado com pelo menos **6 acertos a mais em 30**. Menos que isso é empate.
2. **No empate, ganha quem gastar menos tokens,** se a diferença for de pelo menos **20%**, na soma das medianas das 6 tarefas. Menos que isso é empate mesmo.
3. **Se um lado acertar mais e gastar mais,** o relatório mostra quanto custou cada acerto a mais, sem escolher um vencedor geral.

As linhas de 6 acertos e de 20% são uma convenção, e não um teste estatístico: 30 tentativas em 6 tarefas são poucas.

**Por alvo,** o relatório mostra os acertos e os gastos de cada lado, sem declarar vencedor: são só 15 tentativas em cada.

## O que o experimento não mede

- **Pedidos vagos.** As specs são detalhadas e iguais para os dois lados. Saber se a Fábrica entende um pedido de uma linha exige outro teste.
- **Qualidade que os testes não veem,** como a clareza do código.

## O agente sozinho está congelado

| O que | Valor |
| --- | --- |
| Código da Fábrica | commit `d9fe1e4` |
| Modelo | `claude-sonnet-5-5` |
| Programa do agente | Claude Code 2.1.354 |
| Limites | 60 min por tentativa, até 3 voltas por teste vermelho |

Ele foi ajustado só em 4 tarefas de treino, que não estão entre as 6. Foi usado 1 ciclo de ajuste, de no máximo 3 ([ADR 13](../adr/0013-compilar-so-no-fim.md)). A equipe terá o mesmo máximo.

**A equipe ainda não existe, e o agente sozinho faz a prova primeiro.** Para os erros dele não guiarem a construção da equipe, os detalhes ficam guardados sem ler até ela ser congelada. Até lá, só são vistos os acertos, os tokens, o custo e o tempo.

## Hashes

As specs, os testes escondidos e as soluções de referência ficam fora do repositório até o fim ([ADR 4](../adr/0004-dois-alvos-e-copia-isolada.md)). Com os arquivos publicados, estes valores mostram que eles não mudaram depois dos resultados.

| Tarefa | O que | SHA-256 |
| --- | --- | --- |
| R1 | Spec | `a9be542bfe3085d81b3d6b785068d030093dbe00903970a23f77ae5bf25a296b` |
| R1 | Testes escondidos | `3bc23c9397d6dea17ba8847269060e8faa37aa35d67ec26900d7524e744374f0` |
| R1 | Arquivo da tarefa | `10e0f07501b0ffd53f957c8fe587ee100a50a309d5bd21175f452dc6fed1d93a` |
| R2 | Spec | `03fbba1edbd77000fd976d1c53a3ec9bc505da787675e316d05debbcef4cc7c0` |
| R2 | Testes escondidos | `af7b6baef4a1f7e373b9ed64074f9a2731e89069e78ad06f4a6482ff7e40bdc9` |
| R2 | Arquivo da tarefa | `aae41d82a2fc81e62a5fcb7a9f828295ea49f39e6be73fbc6e6b0ffa02e63386` |
| R3 | Spec | `af0b151b2355400c00300f33d9edeff44ff1bbd6a942e2dc912d8c98e0e3cfa0` |
| R3 | Testes escondidos | `5cc0ed08f2f41a1c0ebed2b6eedf5c7b60d7968b198628de4618e99ecc3238cf` |
| R3 | Arquivo da tarefa | `8a03b5159964224eadc3007810e79375620bd703eb50b6af3183b8f6cb5b0523` |
| C1 | Spec | `ad3e1f9605699daaa3fb5f999580d9ff0b674552c80579f455c1d57ef0fda6d0` |
| C1 | Testes escondidos | `3c203031e847e3b32d5e15be3aea9faeee707365709fbec0f080c475679f0910` |
| C1 | Arquivo da tarefa | `7ce328fac0408fb47f86c1c05caffefcc8526ebdf543ef8eb4688cf1de797ba3` |
| C2 | Spec | `4d2788630fb26b1a649a2959dadf334f015d454e11e2c5677f1a3fbca9355f56` |
| C2 | Testes escondidos | `a433433f4756ad8c1589da5d4eb40ebeb99ca1be43fbecc74871b18b64a740d9` |
| C2 | Arquivo da tarefa | `93d9e92e63d228bc1bdeeb3c90fffc5d3843f77a1d8933d34728d98e421f6507` |
| C3 | Spec | `b026f749d3a66409d2462b81eededf7d8baa98964ae86b7f056e1e01e0e192cd` |
| C3 | Testes escondidos | `811a9fe99335b241343614aad7759f274af13b820aab1a4460e31e6a739a3d6f` |
| C3 | Arquivo da tarefa | `b0a45a64a73907edb829d964c9b06bba24b56b08cf1d77373c703af7ebb6902f` |
| C1 a C3 | Apoio comum dos testes | `217dc1fc79d55a43e2a4cf263a3f8ee2a5dae58daf11857514c62729489378dd` |

Uma pasta de testes tem um hash só, calculado dentro dela:

```bash
find . -type f | LC_ALL=C sort | xargs sha256sum | sha256sum
```

## Limites conhecidos

- As specs, os testes escondidos e as soluções de referência foram escritos com IA e revisados por uma pessoa ([ADR 5](../adr/0005-autoria-do-material-do-experimento.md)).
- O código que o agente escreve roda sem isolamento e com acesso à internet, até existir o sandbox. As ferramentas do agente não têm internet e só alcançam a cópia do alvo.
- O modelo pode conhecer melhor o assunto do Rastreio, um exemplo comum, do que o do Catálogo.

## Mudanças

Nenhuma.
