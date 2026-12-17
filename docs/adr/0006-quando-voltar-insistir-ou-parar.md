# ADR 6: Quando a execução volta, insiste ou para

**Status:** Aceita em 16/12/2026. Completa o [ADR 2](0002-workflow-em-codigo.md), que definiu os estados.

## Contexto

O ADR 2 diz quais são os estados de uma execução e que a ordem entre eles é decidida por código. Faltava dizer o que acontece fora do caminho feliz: uma pessoa recusa a spec, a correção não funciona, os tokens acabam, o Docker cai, o agente tenta algo proibido.

Características que pesam na escolha:

- **Insistir custa tokens.** Repetir uma correção que não muda nada é gasto sem retorno.
- **Desistir cedo também custa:** joga fora um trabalho que podia dar certo.
- **O motivo da parada precisa ser claro.** No experimento, uma falha do Docker não pode contar como erro do agente.

## Decisão

**Cada parada tem uma regra e um estado final próprios. Os números são parâmetros, e as regras são as mesmas em toda execução.**

| Situação | O que acontece |
| --- | --- |
| A pessoa recusa a spec ou o plano | Volta para `PLANNING` com o comentário. Se só o plano foi recusado e a spec não mudou, a aprovação da spec continua valendo |
| A verificação falha | Vai para `FIXING`, até o limite de correções. A primeira versão do código não conta |
| A última correção permitida ainda falha | `ESCALATED` |
| O mesmo erro aparece 3 vezes seguidas | `ESCALATED`: duas correções não mudaram nada |
| Dois erros se alternam (A, B, A, B) | `ESCALATED`: cada correção desfaz a anterior |
| Os tokens acabam | Nenhum passo que usa o modelo começa. Código já escrito ainda é verificado: verde, é entregue; vermelho, `ABORTED` |
| O tempo acaba | `ABORTED` ao fim do passo atual, se ainda houver trabalho pela frente. A espera por aprovação não conta |
| Docker, Git ou a API do modelo não funciona | O passo tenta de novo algumas vezes. Se não voltar, `FAILED` |
| O agente tenta editar um caminho protegido e é bloqueado | Fica registrado, e a execução continua |
| O agente acessa a rede ou credenciais, ou altera um caminho protegido apesar do bloqueio | `VIOLATION` |

De onde se chega a cada parada:

| Estado final | Vem de |
| --- | --- |
| `ESCALATED` | `VERIFYING` |
| `ABORTED` | Qualquer estado não final |
| `FAILED` | Qualquer estado não final, menos os dois de espera por aprovação, em que nada está rodando |
| `VIOLATION` | Estados com sandbox aberto: `PLANNING`, `TESTGEN`, `BUILDING`, `VERIFYING` e `FIXING` |

Se duas paradas valerem ao mesmo tempo, segurança vem primeiro, depois infraestrutura, repetição ou limite de correções, e por último o orçamento.

**As regras ficam numa função pura,** a classe `Workflow`: recebe a execução e o resultado do passo e devolve a transição. Ela não chama o modelo, não lê arquivos e não olha o relógio. Um resultado que não combina com o estado, ou que é de outra versão do código, é recusado.

**As garantias são testadas com sequências aleatórias,** com o jetCheck: milhares de execuções sorteadas, conferindo em cada uma que, por exemplo, nenhuma entrega acontece sem verificação verde do código final.

## Alternativas consideradas

**Encerrar a execução quando a spec é recusada.** Mais simples, mas recusar um rascunho é o uso normal, e não uma falha.

**Desistir na segunda vez que o mesmo erro aparece.** Gasta menos, mas uma única correção ruim encerraria a tarefa.

**Parar na hora em que os tokens acabam.** Regra mais simples, mas descarta código pronto, e a verificação não gasta tokens.

**Encerrar em qualquer tentativa proibida.** Mais rígido, mas um agente que tenta editar um teste e é barrado não causou dano, e a execução ainda pode terminar bem.

## Consequências

Positivas:

- O estado final já diz o motivo, e cada um entra no resultado do experimento de um jeito.
- Como a função é pura, milhares de execuções são testadas em segundos, sem modelo nem Docker.

Negativas e limites aceitos:

- **O gasto pode passar um pouco do limite.** O custo de um passo só é conhecido quando ele termina. O que a regra garante é que nenhum passo com modelo começa sem saldo.
- **A repetição depende de como o erro é identificado.** Se a identificação incluir a hora ou o número da linha, dois erros iguais parecem diferentes. Isso fica para o Verificador.
- **Ainda não há como uma pessoa cancelar** uma execução parada na aprovação.
- **As novas tentativas e o bloqueio de edição** dependem dos adaptadores reais. Aqui só entra o que a execução faz com o resultado deles.
