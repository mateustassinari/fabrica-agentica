# ADR 9: Revisor de segurança obrigatório, além da análise automática

**Status:** Aceita em 21/12/2026

## Contexto

O Verificador da Fábrica não usa IA: ele roda o build, os testes, as regras de arquitetura e a análise automática de segurança. Essa análise procura padrões conhecidos no código, como SQL montado com texto do usuário (SAST), e vulnerabilidades conhecidas nas bibliotecas (SCA). Um achado alto ou crítico impede a entrega e volta para correção, como um teste que falha.

Padrões não bastam. Uma falha de lógica, como um endpoint que mostra a encomenda de outra pessoa ou uma regra de negócio fácil de contornar, passa pela análise automática. Para achá-la, é preciso ler o código entendendo o que ele deveria fazer.

Características que pesam na escolha:

- **Todo código da Fábrica vai para uma pessoa revisar.** Quanto menos falha de segurança chegar a ela, mais útil é a revisão.
- **Um revisor com IA erra para os dois lados:** inventa problemas e deixa passar outros. O fluxo não pode ficar preso a ele.
- **O experimento compara um agente sozinho com uma equipe de papéis separados.** O revisor é um papel, e o efeito dele precisa aparecer na comparação.

## Decisão

**Um papel com IA revisa a segurança de todo código que a Fábrica gera. Achado grave volta para correção; o resto vai para o relatório do PR.**

- **O revisor lê o diff e as regras do projeto,** com um contexto ou um modelo diferente do de quem escreveu o código, e só com permissão de leitura. Pelo [ADR 8](0008-ia-pelo-claude-code.md), ele trabalha pelo Claude Code.
- **Cada achado traz arquivo, linha, o risco e a severidade,** na mesma escala da análise automática.
- **Achado alto ou crítico volta para o Fixer,** como um teste que falha. Médio ou baixo vai para o relatório do PR, para a pessoa decidir. Achado sem arquivo, linha e risco nunca impede a entrega.
- **As regras de parada do [ADR 6](0006-quando-voltar-insistir-ou-parar.md) valem para os achados:** o mesmo achado três vezes seguidas, ou o vaivém entre dois achados, encerra a execução e chama uma pessoa.
- **A revisão roda depois de o Verificador aprovar,** sobre o mesmo código aprovado. Se o Fixer mudar o código, o Verificador e o revisor rodam de novo.
- **No experimento, só a equipe tem o revisor.** A análise automática vale para os dois lados, porque é verificação, e não papel. O relatório separa o que o revisor achou e a análise automática deixou passar.

## Alternativas consideradas

**Revisor opcional.** Era o plano anterior, e seria o primeiro item a cortar se faltasse tempo. Deixaria as falhas de lógica sem nenhuma verificação antes da revisão humana.

**Só a análise automática.** Sem custo de chamadas e sem falso positivo de IA, mas não vê falha de lógica.

**Revisor também para o agente sozinho.** Deixaria a entrega mais segura nos dois lados, mas o experimento deixaria de medir o efeito do papel separado.

**Qualquer achado impede a entrega.** Mais rígido, mas os falsos positivos fariam o código ir e voltar sem fim.

## Consequências

Positivas:

- Falhas de lógica passam a ter uma verificação antes da revisão humana.
- O relatório do PR mostra à pessoa o que foi apontado e o que já foi corrigido.
- O experimento mede o que o papel acrescenta, e não só se a equipe é melhor no total.

Negativas e limites aceitos:

- **Mais chamadas por tarefa,** que contam no limite da assinatura ou no custo da API.
- **O revisor pode errar.** Um falso positivo grave custa uma volta de correção; uma falha não vista chega à pessoa. O relatório trata os achados do revisor como indícios, e não como prova de que o código é seguro.
- **A máquina de estados muda.** Hoje a revisão só segue para o relatório ou para uma parada por orçamento ou infraestrutura. Ela passa a poder voltar para a correção e a encerrar em `ESCALATED`, junto com o código do revisor.
- **"Grave" depende do julgamento do modelo.** A escala é a mesma da análise automática, mas a nota dada pelo revisor não é determinística.
