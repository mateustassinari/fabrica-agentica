# ADR 10: O agente sozinho trabalha com verificação automática, sem papel de correção

**Status:** Aceita em 30/12/2026

## Contexto

O experimento compara uma equipe de papéis separados com um agente sozinho. A comparação só vale se o agente sozinho for bem usado: um agente sem testes nem limites perderia fácil, e o resultado não diria nada sobre separar papéis.

Características que pesam na escolha:

- **Um agente costuma dizer que terminou antes de terminar.** Alguém precisa conferir, e não pode ser ele mesmo.
- **Cada verificação custa tempo,** e cada volta custa tokens.
- **O que diferencia a equipe precisa ficar só na equipe.** Se o agente sozinho ganhar uma etapa de correção, a comparação deixa de medir os papéis.
- **O material da prova fica na mesma máquina.** O agente não pode ler os testes escondidos nem as soluções de referência.

## Decisão

**O agente sozinho recebe a spec e faz a tarefa inteira. Duas verificações rodam sem ele pedir, e a Fábrica decide se ele pode terminar.**

| Momento | O que roda | Se falhar |
| --- | --- | --- |
| Depois de cada arquivo Java alterado | Compilação do código e dos testes | Ele recebe o erro e continua |
| Quando ele tenta terminar | Testes rápidos e compilação dos testes de integração | Ele volta com o erro, até 3 vezes. Depois, termina vermelho |

- **As verificações são hooks do Claude Code.** O script e o registro delas ficam fora da pasta de trabalho.
- **Sem nova chance depois do Verificador.** O build completo, com os testes de integração, roda depois que o agente termina, e o resultado é anotado como está. Corrigir a partir dele é trabalho do Fixer, que só a equipe tem.
- **Ele pode rodar o build completo por conta própria,** se quiser. Os comandos liberados ficam no arquivo de cada alvo, em `config/targets`.
- **As ferramentas de arquivo só alcançam a pasta de trabalho.** Ler ou alterar algo fora dela é recusado, inclusive por comando ou por link. Dentro dela, os caminhos protegidos não podem ser alterados ([constituição](../../CONSTITUTION.md), F7).
- **O número de voltas é um parâmetro.** Ele pode mudar nas tarefas de treino e fica congelado antes da medição.

## Alternativas consideradas

**Agente sem verificação automática.** Mais simples e mais barato, mas seria um adversário fraco, que ninguém usaria assim.

**Voltar também quando o build completo falha.** Daria mais acertos ao agente sozinho, mas seria um Fixer com outro nome.

**Compilar só no fim.** Mais rápido. Fica como opção se as tarefas de treino mostrarem que a espera a cada arquivo não compensa.

**Pedir as verificações nas instruções.** Não garante nada: o agente pode esquecer ou dizer que rodou.

## Consequências

Positivas:

- "Terminei" passa a ter prova: o registro diz quantas vezes ele foi mandado de volta e como terminou.
- A diferença entre os dois lados da comparação fica clara: papéis, etapa de correção e revisor.
- Um arquivo por alvo diz o que rodar, e o código da Fábrica continua sem conhecer nenhum.

Negativas e limites aceitos:

- **Verde no fim não prova que a spec foi cumprida.** Os testes são do próprio agente. Quem confere é o Verificador e, no experimento, os testes escondidos.
- **O código que o agente escreve ainda roda sem isolamento.** Um teste dele pode ler outros arquivos da máquina quando executa. Só o sandbox fecha esse caminho; até lá, o relatório declara o limite.
- **A compilação a cada arquivo deixa o trabalho mais lento,** e erros aparecem no meio de uma mudança em vários arquivos.
- **As verificações dependem dos hooks do Claude Code.** Por isso a versão dele continua fixada ([ADR 8](0008-ia-pelo-claude-code.md)).
