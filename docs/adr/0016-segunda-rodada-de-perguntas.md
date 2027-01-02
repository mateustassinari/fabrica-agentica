# ADR 16: O Planner pode perguntar de novo, e a pessoa decide quando basta

**Status:** Aceita em 2/1/2027. Muda, no [ADR 14](0014-planner-pergunta-antes-da-spec.md), a rodada única de perguntas e a forma de citar uma resposta; o resto dele continua valendo.

## Contexto

O ADR 14 deixou uma rodada só de perguntas, até as medidas mostrarem que não bastava. Elas mostraram.

O teste usou as 4 tarefas de treino, cujas regras já tinham sido decididas por uma pessoa. O Planner recebeu cada uma como um pedido de uma frase, 3 vezes, com as perguntas respondidas a partir das regras já decididas. Depois, cada spec foi comparada com elas, em 41 decisões por rodada completa.

Com uma rodada, 74% das decisões saíram certas. Os erros tinham três causas:

- **Uma resposta pode trazer um dado novo.** A pessoa diz que o cadastro tem um código, e o Planner já não pode perguntar como ele é.
- **Perguntas gastas com o óbvio,** enquanto formatos e limites ficavam de fora.
- **Uma resposta pela metade era tratada como completa.** "Maiúsculas não importam; acentos, não sei" só podia ser citada como resposta, e o que a pessoa não sabia aparecia como decisão dela.

## Decisão

**Depois das respostas, o Planner pode fazer mais uma rodada, de até 3 perguntas, só sobre o que elas abriram. Daí em diante, só se a pessoa pedir.**

- **Se nada ficou aberto, ele segue direto para a spec.**
- **`/fim` para as perguntas a qualquer momento.** O que faltou responder usa a sugestão, marcada como suposição, e a spec é escrita.
- **`/mais`, no fim da segunda rodada, pede outra de até 3 perguntas,** quantas vezes a pessoa quiser, até o limite de tokens da execução. Nela o Planner também pode tocar em uma parte do pedido que ninguém comentou.
- **As instruções dizem onde as dúvidas costumam estar:** valores que só a pessoa sabe, formato e limites, o que não pode repetir, dado ambíguo e o mesmo defeito em outro lugar.
- **O que quase todo mundo responderia igual não vira pergunta,** e sim suposição.
- **Uma resposta pode ser citada como `resposta N` e como `suposição N`.** O contrário continua proibido: o que a pessoa não soube responder nunca aparece como resposta dela.

O critério para aceitar foi escrito antes de medir: pelo menos 80% das decisões certas, nenhuma essencial errada sem a marca de suposição e no máximo uma funcionalidade inventada.

| Nas 12 specs | Uma rodada | Duas rodadas |
| --- | --- | --- |
| Decisões certas | 91 de 123 (74%) | 117 de 123 (95%) |
| Essencial errada sem marca de suposição | sim | nenhuma |
| Funcionalidade inventada | nenhuma | nenhuma |
| Tokens por spec, em média | 107 mil | 127 mil |
| Tempo do agente por spec, em média | 46 s | 51 s |

Os dois comandos foram medidos nas mesmas tarefas:

| Comando | Como foi medido | Decisões certas | Essencial errada sem marca | Inventadas |
| --- | --- | --- | --- | --- |
| `/fim` | Logo na primeira pergunta, sem resposta nenhuma, em 12 specs | 66 de 123 (54%) | nenhuma | 1 |
| `/mais` | Uma rodada extra, nas 9 specs que tiveram a segunda | de 93 para 97, em 98 | nenhuma | nenhuma |

O `/fim` na primeira pergunta é o pior caso: quase metade sai diferente do que a pessoa queria, mas as decisões essenciais erradas aparecem marcadas como suposição. Uma spec ainda esqueceu a principal: corrigiu outro defeito, parecido com o pedido. O `/mais` corrigiu 4 dos 5 erros que restavam; em 4 das 9 vezes, o Planner respondeu que não tinha mais dúvidas.

## Alternativas consideradas

**Mais perguntas na primeira rodada.** Não resolve o dado que só aparece na resposta, e cansa quem usa.

**O Planner perguntar até se dar por satisfeito.** Cobre mais casos, mas não há hora clara de parar, e cada rodada custa. Quem sabe se vale a pena é a pessoa.

**Só melhorar as instruções.** Mais barato, mas deixaria de fora a primeira causa.

## Consequências

Positivas:

- As specs erram menos, e o que elas completam sozinhas fica visível.

Negativas e limites aceitos:

- **A medida é otimista.** As instruções foram ajustadas olhando os erros das mesmas 4 tarefas, as respostas foram simuladas e as notas foram dadas com IA. Falta medir com pedidos novos, de uma pessoa.
- **Parar cedo sai caro em outro lugar.** Com `/fim` na primeira pergunta, a spec gasta os mesmos tokens e precisa ser lida inteira. Para um preço que só a pessoa sabe, o Planner inventou uma tabela, marcada como suposição.
- **O Planner às vezes insiste** em algo que a pessoa já disse não saber.
- **Cada spec custa cerca de 19% mais tokens.**
