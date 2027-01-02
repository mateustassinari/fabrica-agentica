# ADR 15: A spec é aprovada antes do plano, e a execução espera pela pessoa sem ficar ligada

**Status:** Aceita em 2/1/2027. Muda o começo do fluxo de estados do [ADR 2](0002-workflow-em-codigo.md) e do [ADR 6](0006-quando-voltar-insistir-ou-parar.md); o resto deles continua valendo.

## Contexto

O [ADR 14](0014-planner-pergunta-antes-da-spec.md) criou o Planner, que pergunta e escreve a spec em um comando só. Fechar o terminal no meio perdia as respostas, e nada registrava que uma pessoa leu e aprovou o resultado.

Características que pesam na escolha:

- **Uma pessoa pode demorar horas ou dias** para responder ou aprovar. Nenhum processo deve ficar ligado esperando.
- **O que já custou tokens, ou tempo da pessoa, não pode se perder.**
- **Uma spec recusada muda o plano inteiro.** O fluxo do ADR 2 pedia os dois juntos, e o plano de uma spec recusada é gasto sem retorno.
- **Corrigir uma palavra à mão é mais rápido** do que explicar a correção para um agente.

## Decisão

**As perguntas, a spec e o plano viram etapas separadas. Cada uma é gravada quando termina, e a execução para nos pontos em que depende de uma pessoa.**

```
NEW → ASKING → AWAITING_ANSWERS → SPECIFYING → AWAITING_SPEC_APPROVAL → PLANNING → AWAITING_PLAN_APPROVAL → ...
                                      ↑________ recusou, com o motivo
```

- **Um comando continua tudo.** `fabrica resume` vê onde a execução está e faz o próximo passo: pergunta o que falta, mostra a spec para aprovar ou refaz o passo interrompido. `fabrica runs` lista o que está em andamento.
- **Cada resposta é gravada na hora.** "Não sei" é uma resposta, e a pergunta não volta.
- **A pessoa pode editar a spec.** A aprovação vale para o texto exato do arquivo naquele momento. Se ele mudar depois, a execução volta a esperar aprovação.
- **Recusar pede um motivo.** O Planner reescreve a partir do texto atual, com as edições da pessoa, sem fazer perguntas novas. Cada versão é um arquivo novo, e o que vem do motivo tem a origem `correção`.
- **Um passo que falha antes da aprovação não encerra a execução.** Com o limite de uso da conta esgotado, por exemplo, ela fica onde estava, e a pessoa decide quando tentar de novo. O gasto entra na conta.
- **O plano fica para depois da aprovação da spec.** Ele entra junto com o Builder; até lá, a execução para em "spec aprovada".
- **Um comando por vez em cada execução,** com uma trava em arquivo que some se o processo cair.
- **O limite passa a 600 mil tokens na soma de todas as etapas,** para caberem as reescritas, e a 1 hora de trabalho do agente.

## Alternativas consideradas

**Comandos separados para responder, aprovar e recusar.** Melhor para scripts. Mas a pessoa teria de saber em que ponto a execução está para escolher o comando certo.

**Aprovar spec e plano juntos, como no ADR 2.** Uma parada a menos, mas paga pelo plano de uma spec que pode ser recusada.

**Guardar só os arquivos, sem passar pelos estados.** Menos código, mas a aprovação ficaria fora das garantias que os testes do fluxo já conferem.

**Recusar uma spec editada fora do formato.** Evitaria avisos, mas a palavra final é da pessoa. Os problemas de formato aparecem como aviso.

## Consequências

Positivas:

- Uma spec pode ser respondida hoje e aprovada amanhã, sem processo ligado nem token gasto na espera.
- O histórico mostra quem aprovou e por que as versões anteriores foram recusadas.

Negativas e limites aceitos:

- **O `fabrica solo` não confere a aprovação.** Ele é o agente congelado do experimento e continua recebendo um arquivo. Quem vai exigir a aprovação é o Builder.
- **Matar a Fábrica à força não encerra o agente que ela chamou.** Ele só lê e termina sozinho, mas o que gastar fica fora da conta. A cópia do projeto também fica para trás.
- **Uma edição só é percebida quando um comando roda.**
- **A aprovação registra o usuário da máquina,** sem provar quem é a pessoa.
- **Com os tokens esgotados, a spec escrita ainda pode ser aprovada, mas a execução termina ali,** porque a próxima etapa usa o modelo.
