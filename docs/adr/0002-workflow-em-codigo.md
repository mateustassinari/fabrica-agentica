# ADR 2: Workflow em código, com o modelo só dentro dos papéis

**Status:** Aceita em 8/12/2026

## Contexto

Uma execução da Fábrica passa por várias etapas: planejar, aprovar a spec e o plano, gerar os testes de aceite, construir, verificar e corrigir até ficar verde ou desistir. Alguém precisa decidir, a cada momento, qual é o próximo passo.

Características que pesam na escolha:

- **Garantias que não podem falhar:** nunca terminar sem a verificação verde sobre o artefato final; nunca passar do limite de iterações nem do orçamento; nunca construir sem a spec aprovada.
- **Execução retomável:** se o processo cair no meio, ele precisa continuar do último passo salvo.
- **Experimento comparável:** a Fábrica compara um agente único com papéis separados. Para a comparação valer, a sequência de passos precisa ser a mesma em todas as rodadas.
- **Custo previsível:** decidir "agora roda o Verificador" não precisa de um modelo; cada decisão tomada por modelo gasta tokens e tempo.

## Decisão

**O fluxo é uma máquina de estados em código, escrita à mão. O modelo de linguagem trabalha só dentro dos papéis.**

```
NEW → PLANNING → AWAITING_SPEC_APPROVAL → AWAITING_PLAN_APPROVAL
    → TESTGEN → BUILDING → VERIFYING ─┬─ verde ─▶ REVIEWING → REPORTING → DONE
                                      └─ falhou ▶ FIXING ─▶ VERIFYING
Terminais: DONE · ESCALATED · ABORTED (orçamento) · FAILED (infra) · VIOLATION (segurança)
```

- **Cada transição depende de um resultado objetivo:** verde ou falhou no Verificador, aprovação conferida pelo hash, orçamento restante, mesmo erro repetido (oscilação).
- **Estados e transições num enum e numa tabela,** sem biblioteca de máquina de estados. Cada transição é gravada como evento, o que permite auditar e retomar.
- **As garantias viram testes,** inclusive testes de propriedade que geram sequências aleatórias de resultados e conferem que nenhuma quebra as regras.
- **Os papéis são chamados pela máquina.** O Planner, o Tester, o Builder e o Fixer usam o modelo para produzir o que cada um produz; nenhum deles escolhe o próximo passo.

## Alternativas consideradas

**Orquestrador LLM (supervisor).** Um modelo recebe o estado e as ferramentas e escolhe o próximo passo. É flexível e pede pouco código de controle. Mas as garantias passam a depender do prompt: o modelo pode declarar a tarefa pronta sem verificar, repetir passos ou entrar em laço. Cada execução segue um fluxo diferente, o que enfraquece o experimento.

**Híbrido: máquina em código com pontos de decisão por modelo.** A máquina manda, mas em pontos marcados um modelo escolhe entre opções fechadas, como corrigir de novo ou replanejar a tarefa depois de duas falhas. Mantém as garantias e acrescenta flexibilidade onde ela ajuda, ao custo de mais uma variável no experimento. Fica registrado como evolução, com o gatilho abaixo.

**Framework de agentes (LangGraph, agentes do Spring AI, subagentes do SDK de agentes).** Menos código, mas o fluxo, o estado salvo e as garantias passam a viver no formato do framework, justamente a parte que este projeto quer construir e mostrar.

**Spring Statemachine.** Guardas, ações e persistência prontos, mas configuração pesada para uma máquina pequena, e o projeto tem pouca manutenção.

## Consequências

Positivas:

- Toda execução tem a mesma forma: o trace, o relatório e a comparação do experimento ficam legíveis.
- As garantias são verificadas por teste, não pedidas ao modelo.
- O custo de controle é zero tokens.

Negativas e limites aceitos:

- **Rígido:** uma tarefa fora do padrão não muda o fluxo sozinha; mudar o fluxo é mudar código.
- **Mais código de controle** do que com um supervisor LLM ou um framework.

**Evolução registrada:** reavaliar o híbrido se o experimento mostrar que mais de um quarto das execuções que terminam em `ESCALATED` empacaram no Fixer por um problema de plano, e não de código.
