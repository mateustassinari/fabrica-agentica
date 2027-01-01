# Resultados do experimento

As regras foram publicadas antes, em [`rules.md`](rules.md). Até agora só o agente sozinho fez a prova. A equipe de agentes ainda não existe.

## O agente sozinho (31/12/2026)

**Acertou 30 de 30.** Nenhuma tentativa foi refeita, e em nenhuma o agente precisou voltar por causa de teste vermelho.

| Tarefa | Acertos | Tokens: mediana (menor a maior) | Tempo do agente | Custo |
| --- | --- | --- | --- | --- |
| R1 | 5 de 5 | 695.427 (582.781 a 743.550) | 265 s | US$ 0,64 |
| R2 | 5 de 5 | 861.905 (786.604 a 1.468.891) | 203 s | US$ 0,60 |
| R3 | 5 de 5 | 952.029 (703.891 a 1.131.733) | 204 s | US$ 0,60 |
| **Rastreio, sistema novo** | **15 de 15** | **2.509.361** | **672 s** | **US$ 1,84** |
| C1 | 5 de 5 | 195.014 (158.967 a 267.363) | 58 s | US$ 0,17 |
| C2 | 5 de 5 | 403.477 (377.428 a 490.678) | 105 s | US$ 0,32 |
| C3 | 5 de 5 | 115.428 (100.486 a 159.169) | 71 s | US$ 0,17 |
| **Catálogo, sistema que já existe** | **15 de 15** | **713.919** | **234 s** | **US$ 0,66** |
| **Total** | **30 de 30** | **3.223.280** | **906 s** | **US$ 2,50** |

- Cada linha de tarefa traz a mediana de 5 tentativas. As linhas em negrito somam as medianas.
- Os tokens somam entrada, saída e cache. A leitura do cache conta igual, mas custa bem menos.
- O tempo é só o do agente, sem o Verificador e os testes escondidos.
- O custo é uma estimativa pela tabela da API. As tentativas rodaram em uma assinatura, sem cobrança por uso.

## O que isso muda na comparação

Pelas regras, acerta mais o lado com pelo menos 6 acertos a mais em 30. Como o agente sozinho acertou todas, **a equipe não tem mais como acertar mais.** Para ganhar, ela precisa das duas coisas:

1. empatar em acertos, com pelo menos 25 de 30;
2. gastar pelo menos 20% menos tokens: até 2.578.624 na soma das medianas.

As regras continuam as mesmas.

## O que este resultado não diz

- **As tarefas ficaram fáceis para separar os dois lados pelos acertos.** Todas tinham uma spec detalhada, e o agente resolveu cada uma em poucos minutos.
- **Não vale para pedidos vagos nem para tarefas maiores,** que não foram medidos.
- **Acertar é passar no Verificador e nos testes escondidos.** Clareza do código e segurança não entraram na nota.
