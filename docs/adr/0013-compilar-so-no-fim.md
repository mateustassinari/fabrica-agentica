# ADR 13: O projeto é compilado quando o agente termina, e não a cada arquivo

**Status:** Aceita em 30/12/2026. Substitui, no [ADR 10](0010-agente-sozinho.md), a compilação depois de cada arquivo alterado; o resto dele continua valendo.

## Contexto

O ADR 10 fazia o projeto ser compilado depois de cada arquivo Java alterado, para o agente achar os erros cedo. Ele já registrava a dúvida: a espera compensa?

As tarefas de treino responderam. Com a compilação a cada arquivo, as verificações automáticas tomaram 57% do tempo do agente. Em 111 compilações, 41 devolveram erro, e pelo menos parte deles era esperada, no meio de uma mudança em vários arquivos.

## Decisão

**Só a verificação do fim roda sozinha: testes rápidos e compilação dos testes de integração. O agente pode compilar antes, quando quiser.**

As duas formas foram medidas nas mesmas 4 tarefas de treino, 3 vezes cada. O critério para trocar foi escrito antes de medir: acertar as 12, reduzir o tempo em pelo menos 20% e não aumentar os tokens em mais de 10%.

| Soma das medianas das 4 tarefas | A cada arquivo | Só no fim |
| --- | --- | --- |
| Acertos | 12 de 12 | 12 de 12 |
| Tempo do agente | 403 s | 300 s (−26%) |
| Tokens | 730.684 | 621.143 (−15%) |

- **Vale para os dois alvos.**
- **A compilação a cada arquivo continua disponível.** Um alvo que informar `after-edit` volta a ter.
- **Os dois lados do experimento usam a mesma regra.** Senão, a comparação mediria a espera, e não os papéis.

## Alternativas consideradas

**Manter a compilação a cada arquivo.** Acertou o mesmo, com mais tempo e mais tokens.

**Compilar a cada arquivo só no alvo pequeno.** O tempo também caiu nele, e dois jeitos de trabalhar complicariam a comparação entre os alvos.

## Consequências

Positivas:

- O agente termina antes, e não recebe erros de uma mudança que ainda está fazendo.

Negativas e limites aceitos:

- **Um erro de compilação pode aparecer só no fim,** com mais arquivos para revisar. Nas 12 tentativas isso não impediu nenhum acerto.
- **A medida é pequena.** Foram 3 repetições por tarefa: a direção do tempo foi a mesma nas quatro, mas o tamanho do ganho varia. Em uma delas, os tokens subiram.
- **As tarefas de treino são menores que as do experimento.** Em uma mudança grande, achar o erro cedo pode valer mais.
