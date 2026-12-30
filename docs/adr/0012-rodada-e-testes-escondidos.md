# ADR 12: Uma tentativa só acerta se todos os testes escondidos passarem

**Status:** Aceita em 30/12/2026

## Contexto

O Verificador diz se a entrega compila, passa nos testes e respeita as regras. Ele não diz se a spec foi cumprida: os testes novos são do próprio agente, e ele pode ter entendido errado. Além disso, o mesmo agente, com a mesma tarefa, acerta em uma vez e erra em outra. Uma tentativa só não mede nada.

Características que pesam na escolha:

- **Quem confere não pode ser quem escreveu.** Os testes que dão a nota precisam ser outros.
- **A nota precisa ser difícil de discutir.** Os dois lados do experimento vão ser comparados por ela.
- **Uma falha da máquina não é erro do agente,** como no [ADR 11](0011-verificador.md).
- **Uma rodada demora e pode parar no meio.** A conta usada tem limite de uso.

## Decisão

**Uma rodada repete a mesma tarefa, sempre do zero. Uma tentativa acerta quando o Verificador aprova e todos os testes escondidos passam.**

| O que aconteceu | Nota |
| --- | --- |
| Aprovado, e todos os testes escondidos passaram | Acertou |
| Aprovado, e um teste escondido falhou | Errou; a tabela mostra quantos passaram |
| Reprovado pelo Verificador | Errou |
| O agente gastou todo o tempo | Errou |
| Docker, programa do agente ou limite de uso da conta falhou | Não conta, e a rodada faz outra |

- **Os testes escondidos rodam em outra cópia limpa,** com o código que o agente entregou e sem os testes dele. O agente não recebe esses testes, e o resultado não volta para ele.
- **Cada tarefa diz quantos testes escondidos tem.** Se um número diferente rodar e passar, a rodada para com erro, em vez de dar uma nota falsa.
- **O mesmo comando continua uma rodada que parou.** Isso só vale se nada mudou. A spec, o commit de partida, o modelo, as instruções, os limites, a versão do agente e os testes escondidos identificam a rodada. Com qualquer diferença, começa outra.
- **Toda tentativa que começa fica registrada,** também a interrompida. A tabela mostra quantas foram refeitas.
- **Limite de uso para a rodada na hora.** Outras falhas param depois de 3 seguidas.
- **Uma rodada por vez na máquina.** Duas disputariam a memória e mudariam os tempos.

## Alternativas consideradas

**Nota parcial, pela parte dos testes que passou.** Mais generosa, mas depende de quantos testes cada regra tem, e um sistema que erra um caso não está pronto. A contagem aparece ao lado, para informar.

**Contar falha da máquina como erro.** Mais simples, mas mediria o Docker, e não o agente.

**Recomeçar do zero quando uma rodada para.** Evita misturar condições, mas gastaria de novo o que já foi medido.

**Um modelo avaliar a entrega.** Pegaria problemas que os testes não veem, mas a nota mudaria de uma vez para outra.

## Consequências

Positivas:

- Uma entrega aprovada e errada aparece como erro.
- Uma rodada longa sobrevive a uma queda e ao limite da conta.
- O placar sai do que foi gravado, sem rodar nada de novo.

Negativas e limites aceitos:

- **A nota vale tanto quanto os testes escondidos.** Uma regra que eles não conferem passa sem ninguém notar.
- **Escolher quando interromper mudaria o resultado.** O registro não impede isso, mas mostra: as tentativas refeitas aparecem na tabela.
- **Uma mudança no código da Fábrica fora das instruções e das verificações não abre outra rodada.** Durante o experimento, a versão dela fica congelada.
- **Quando o agente é parado pelo tempo, o gasto dele não é conhecido.** Essa tentativa fica fora da mediana de tokens e de custo.
- **O código do agente roda sem isolamento,** e os testes escondidos ficam na mesma máquina. As ferramentas dele não chegam lá, mas um teste escrito por ele poderia. Só o sandbox fecha esse caminho.
