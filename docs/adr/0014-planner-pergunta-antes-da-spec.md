# ADR 14: O Planner lê o projeto, pergunta uma vez e mostra de onde veio cada regra

**Status:** Aceita em 1/1/2027. Muda, no [ADR 8](0008-ia-pelo-claude-code.md), a porta usada para escrever o rascunho da spec; o resto dele continua valendo.

## Contexto

Até aqui, a Fábrica só recebia specs prontas. Uma pessoa de verdade escreve uma frase, como "quero cadastrar categorias", e deixa de fora o que não pensou: pode repetir o nome? Qual o tamanho máximo? Um agente que recebe só a frase escolhe sozinho, e a pessoa descobre a escolha quando o código está pronto.

Características que pesam na escolha:

- **Perguntar o que o código já responde cansa quem usa.** Para saber o que falta, é preciso ler o projeto. O ADR 8 previa o rascunho da spec escrito sem ferramentas, só com texto.
- **Perguntar demais também cansa,** e a pessoa nem sempre sabe responder.
- **Uma regra inventada parece igual a uma regra pedida.** Sem uma marca, quem aprova não sabe onde prestar atenção.

## Decisão

**O Planner trabalha em duas etapas: lê o projeto e faz até 5 perguntas, de uma vez; depois, com as respostas, escreve a spec.**

- **Ele só lê.** Usa a porta do agente, com as ferramentas de ler e procurar arquivos, e nenhuma que altere arquivo ou rode comando. Se a cópia do projeto mudar mesmo assim, a etapa falha.
- **Cada pergunta vem com uma sugestão.** Se a pessoa não souber responder, vale a sugestão, marcada como suposição.
- **Cada regra termina com a origem:** `pedido`, `resposta N`, `projeto` ou `suposição`. O comando lista as suposições no fim.
- **O código confere o formato, e não o modelo:** as seções, a origem de cada regra, se toda pergunta foi usada e se uma suposição não aparece como resposta da pessoa. Fora do formato, o agente corrige uma vez, sem ferramentas. Se ainda assim não servir, o rascunho fica guardado com outro nome.
- **Limites iniciais:** 10 minutos por etapa e 300 mil tokens na soma das duas. Com os tokens esgotados, a próxima etapa não começa, e as respostas da pessoa ficam guardadas.

O resultado é um rascunho. Se as regras estão certas é com quem aprova.

## Alternativas consideradas

**Escrever a spec sem ler o projeto.** Gasta menos, mas perguntaria o que o código já responde e não seguiria o padrão que já existe.

**Conversar por várias rodadas.** Uma resposta pode abrir outra dúvida. Mas não há uma hora clara de parar, e cada rodada custa mais uma leitura. Fica para quando as medidas mostrarem que uma não basta.

**Parar quando a pessoa não souber responder.** Evita suposições, mas trava quem mais precisa de ajuda.

**Escrever sem perguntar e listar as suposições.** Mais rápido, mas transforma toda dúvida em correção depois.

## Consequências

Positivas:

- Um pedido de uma frase vira uma spec que o `fabrica solo` já consegue usar.
- Quem aprova vê primeiro o que não disse.

Negativas e limites aceitos:

- **A origem é escrita pelo modelo.** O código confere se ela combina com as respostas, mas não se uma regra marcada como `pedido` estava mesmo no pedido.
- **Muitas suposições escondem as importantes.** Nas primeiras specs, mais da metade das regras tinha alguma.
- **Duas regras podem se contradizer,** e o código não percebe. As instruções pedem essa conferência, sem garantia.
- **Os limites ainda são um ponto de partida.** As 3 primeiras specs gastaram de 54 mil a 202 mil tokens, com 32 a 48 segundos de trabalho do agente.
- **O gasto pode passar do limite,** porque só é conhecido quando a etapa termina.
- **Ainda não há aprovação dentro da Fábrica,** nem como parar e continuar depois: as perguntas e as respostas acontecem no mesmo comando.
