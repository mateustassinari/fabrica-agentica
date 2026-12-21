# ADR 8: A IA trabalha pelo Claude Code, com uma porta separada para texto

**Status:** Aceita em 21/12/2026

## Contexto

O [ADR 2](0002-workflow-em-codigo.md) colocou o modelo só dentro dos papéis: o código decide o fluxo, e o modelo faz o trabalho de cada passo. Faltava decidir como esse trabalho acontece. Escrever código exige mais do que mandar texto e receber texto: o agente precisa ler arquivos, editá-los e rodar o build.

Características que pesam na escolha:

- **O experimento compara um agente sozinho com uma equipe de papéis separados.** Se os dois lados editarem código com ferramentas diferentes, o resultado mede as ferramentas, e não a separação de papéis.
- **O agente sozinho é, por definição, um agente de código pronto,** com permissões e hooks. O Claude Code é exatamente isso.
- **Ferramentas de edição, contexto longo e permissões levam semanas para ficar boas,** e não são o que o projeto quer estudar.
- **Quem olha o repositório precisa conseguir rodá-lo** sem conta nem custo.
- **Durante o desenvolvimento, a Fábrica usa o login de uma assinatura do Claude.** O Claude Code chamado por programa conta no limite da assinatura. Já a API, usada por bibliotecas como o Spring AI, é cobrada por token, à parte.

## Decisão

**Os papéis que mexem em código usam o Claude Code. Os que só escrevem texto ficam atrás de uma porta própria, que por enquanto também usa o Claude Code.**

| Porta | Para quê | Papéis | Adaptadores |
| --- | --- | --- | --- |
| **Agente** | Trabalhar em uma pasta: ler, editar e rodar comandos | Builder, Fixer e Tester; o agente sozinho do baseline | Claude Code chamado por programa (`claude -p`) |
| **Texto** | Pergunta e resposta, sem ferramentas | Rascunho de spec e de plano; revisor | Claude Code sem ferramentas, por enquanto; Spring AI quando houver chave de API |

- **O baseline e a equipe usam o mesmo Claude Code,** com a mesma versão e as mesmas permissões. A versão fica fixada, como qualquer dependência.
- **O adaptador do Spring AI é escrito e testado com respostas gravadas.** Ele passa a ser usado nos papéis de texto quando houver uma chave de API; até lá, uma configuração escolhe o Claude Code.
- **Os tokens de cada chamada são registrados** nas duas portas, com o modelo usado. O custo de uma execução é calculado pelos preços da API, mesmo quando a chamada conta no limite da assinatura.
- **A regra F2 da [constituição](../../CONSTITUTION.md) vale para as duas portas:** nenhuma biblioteca de modelo nem chamada ao Claude Code fora dos adaptadores delas. O texto do artigo muda junto com o código das portas.
- **Quando a assinatura atinge o limite, o passo falha como infraestrutura,** como define o [ADR 6](0006-quando-voltar-insistir-ou-parar.md), e pode ser refeito quando o limite renovar.

Quem vê o repositório tem três formas de rodar a Fábrica:

1. **Só os testes, sem conta:** `./gradlew build`. Tudo que fala com a IA é testado com respostas gravadas.
2. **Uma execução gravada, sem conta:** o repositório traz uma execução real de uma tarefa de treino, que um comando repete sem chamar a IA. Nunca é uma das tarefas do experimento.
3. **De verdade, com a conta da pessoa:** o Claude Code logado no plano dela, ou uma chave de API em `ANTHROPIC_API_KEY`, que também permite usar o Spring AI nos papéis de texto.

## Alternativas consideradas

**Ciclo próprio em Java em todos os papéis,** chamando a API e com ferramentas de edição escritas por nós. Dá controle total e mais código Java para mostrar. Mas seriam semanas construindo ferramentas, o experimento passaria a medir também a qualidade desse ciclo, e o agente sozinho teria de usá-lo, deixando de ser um agente de código pronto. E toda chamada seria cobrada à parte.

**Claude Code em tudo, sem porta de texto.** Menos código hoje. Mas os papéis de texto ficariam presos ao Claude Code, e trocar depois exigiria mexer neles.

**Spring AI nos papéis de texto desde já.** É o desenho final, mas cobraria cada chamada desde o desenvolvimento.

**Agentes hospedados pela Anthropic (Managed Agents).** Nada para hospedar. Mas o ambiente do agente ficaria fora da Fábrica, longe do sandbox próprio e sem rede que a constituição exige, e o serviço ainda está em beta.

**Modelo gratuito rodando na máquina.** Sem custo, mas bem mais fraco, e o resultado não diria nada sobre o uso real.

## Consequências

Positivas:

- A comparação do experimento muda só a separação de papéis: o agente que edita código é o mesmo.
- Ninguém precisa de conta para ver os testes passarem e uma execução de ponta a ponta.
- Trocar o Claude Code pelo Spring AI nos papéis de texto é configuração, não código novo.

Negativas e limites aceitos:

- **O limite da assinatura pode parar uma rodada longa no meio.** Se o experimento não couber nele, o custo de usar a API é calculado com os tokens medidos antes de decidir.
- **O Claude Code é uma dependência externa ao Gradle.** Uma versão nova pode mudar o comportamento; por isso a versão é fixada e registrada em cada execução.
- **Menos controle sobre o contexto de cada papel** do que num ciclo próprio: o que cada um vê é definido pelas instruções, pela pasta e pelas permissões dadas ao Claude Code.
- **As regras de uso da assinatura para automação podem mudar.** Se mudarem, a saída é a chave de API, sem mudança de código.
- **O adaptador do Spring AI só é provado com respostas gravadas** até haver uma chave de API.
- **O Claude Code precisa de rede e de credencial para falar com o modelo,** e a regra F6 proíbe as duas no sandbox do agente. A regra continua valendo: os comandos do agente rodam sem rede e sem credenciais, e a forma de manter o Claude Code fora desse alcance é decidida junto com o sandbox. Até lá, as rodadas declaram que não tinham sandbox, como prevê o [ADR 4](0004-dois-alvos-e-copia-isolada.md).
