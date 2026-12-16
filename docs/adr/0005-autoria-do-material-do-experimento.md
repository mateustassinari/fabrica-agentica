# ADR 5: Material do experimento escrito com IA e revisado por uma pessoa

**Status:** Aceita em 16/12/2026. Substitui, no [ADR 4](0004-dois-alvos-e-copia-isolada.md), a regra sobre quem escreve as specs, as soluções de referência e os testes escondidos. O resto do ADR 4 continua valendo.

## Contexto

O ADR 4 definiu que uma pessoa escreveria todo o material do experimento: as specs das seis tarefas, as soluções de referência e os testes escondidos. O motivo era não medir a IA contra o próprio estilo.

Ao detalhar esse trabalho, dois pontos pesaram:

- **O custo é alto e vem antes da Fábrica.** Seria o maior esforço manual do projeto, gasto em material de apoio, e não no orquestrador que o projeto quer construir.
- **O risco não é igual em cada peça.** A solução de referência não avalia ninguém: ela só é o ponto de partida da tarefa seguinte. Já os testes escondidos decidem o resultado, mas são os mesmos para o agente único e para os papéis separados.

Nenhuma rodada foi feita até aqui, então a mudança não afeta resultado nenhum.

## Decisão

**Uma pessoa decide as regras e aprova o material. Um modelo de linguagem escreve.**

| Material | Quem decide | Quem escreve | O que a revisão humana confere |
| --- | --- | --- | --- |
| Spec | Pessoa, respondendo às dúvidas de cada regra | Modelo | Se o texto diz o que foi decidido |
| Solução de referência | — | Modelo | Se cumpre a spec, como em qualquer PR |
| Testes escondidos | — | Modelo, a partir da spec aprovada | Se cada teste cobra uma regra que está na spec |

Regras para o material valer:

- **Cada teste escondido aponta a regra da spec que ele cobra.** Teste sem regra correspondente sai.
- **Os testes escondidos precisam passar na solução de referência e falhar em versões com defeito,** criadas de propósito. Assim, sabe-se que eles pegam erro de verdade.
- **O material fica congelado antes da primeira rodada,** com o hash dos testes escondidos publicado, como o ADR 4 define.
- **Os testes escondidos não são usados para ajustar a Fábrica.** Os ajustes usam só tarefas de treino, que não contam no resultado.
- **O relatório declara a autoria:** testes escritos por IA e revisados por uma pessoa, com o nome do modelo.

## Alternativas consideradas

**Manter tudo escrito por uma pessoa.** É o desenho mais forte contra o viés. Mas o custo atrasaria o projeto inteiro, e a revisão com testes de defeito cobre boa parte do risco.

**Escrever à mão só os testes escondidos.** Reduz o viés onde ele mais pesa. Ainda seriam seis conjuntos de testes antes da primeira rodada. Fica como opção se a revisão mostrar que os testes do modelo são fracos.

**Abandonar o experimento e só demonstrar a Fábrica.** É o caminho mais curto, mas deixa sem resposta a pergunta do projeto: em que condições separar papéis compensa.

## Consequências

Positivas:

- O esforço humano vai para decidir regras e revisar, que é também o modo de uso previsto para a Fábrica.
- A ligação entre teste e regra deixa a revisão objetiva.

Negativas e limites aceitos:

- **Viés possível:** um modelo pode deixar de testar justamente o erro que outro modelo comete. Os dois lados enfrentam os mesmos testes, mas não dá para garantir que o efeito seja igual nos dois.
- **Os defeitos escapados podem ser subestimados,** pelo mesmo motivo. O relatório trata o número como um mínimo.
- **O resultado depende da qualidade da revisão.** Um teste errado aprovado por descuido conta contra os dois lados.
