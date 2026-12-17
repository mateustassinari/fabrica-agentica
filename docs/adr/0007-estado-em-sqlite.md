# ADR 7: Estado atual e histórico em SQLite, gravados juntos

**Status:** Aceita em 17/12/2026

## Contexto

Uma execução pode levar horas: ela espera uma pessoa aprovar, chama o modelo várias vezes e roda builds. O processo pode cair no meio, e o que já foi pago em tokens e aprovado por uma pessoa não pode se perder.

O [ADR 1](0001-java-spring-boot-cli.md) já definiu o SQLite: a Fábrica é um processo só, na máquina de quem a usa, sem servidor de banco. Faltava decidir o que gravar e como retomar.

Características que pesam na escolha:

- **Retomar precisa ser simples:** saber onde a execução está e o que falta.
- **O histórico serve de prova:** o experimento depende de saber o que aconteceu em cada execução.
- **O agente trabalha em uma pasta da mesma máquina** e não pode alcançar esses dados.

## Decisão

**Uma tabela guarda onde cada execução está, e outra guarda tudo o que aconteceu. As duas são gravadas na mesma transação.**

- **`run`** tem o estado atual e o progresso: versões da spec, do plano e do código, aprovações, correções e gastos. **`run_error`** guarda o erro de cada verificação.
- **`run_event`** tem uma linha por transição. O banco recusa alteração e exclusão nessa tabela.
- **Só se grava a partir do estado atual.** Se outro comando já avançou a execução, a gravação é recusada.
- **O arquivo fica em `~/.fabrica/fabrica.db`,** fora de qualquer repositório e da pasta em que o agente trabalha. `FABRICA_STATE_FILE` muda o lugar.
- **Depois de uma queda, o passo interrompido é refeito do começo,** a partir do último estado gravado.
- **O acesso usa o driver `sqlite-jdbc`, o `JdbcClient` do Spring e o Flyway,** com as versões fixadas pelo Spring Boot. O banco só é aberto quando um comando precisa dele.

## Alternativas consideradas

**Event sourcing.** Guardar só os eventos e recalcular o estado a partir deles. É uma fonte única, sem risco de as duas tabelas divergirem. Mas cada evento teria de carregar todos os dados da mudança, e os formatos antigos precisariam ser lidos para sempre. A transação única já evita a divergência com menos código.

**Arquivos JSON, um por execução.** Sem dependência nenhuma, mas gravar dois arquivos juntos, recusar escrita concorrente e mudar o formato depois seriam código nosso.

**Só o driver, sem `JdbcClient` nem Flyway.** Menos dependências, mas a leitura das linhas e a atualização das tabelas seriam escritas e testadas à mão.

**Encerrar a execução interrompida e começar outra.** Mais simples, mas perde a spec aprovada e o código já escrito.

## Consequências

Positivas:

- Um `kill -9` no meio da gravação não deixa a execução pela metade. Há um teste que faz isso várias vezes.
- Os testes de contrato do estado rodam no banco e no fake, então o fake não promete o que o banco não faz.

Negativas e limites aceitos:

- **Os tokens do passo interrompido não entram na conta,** porque o gasto só é gravado quando o passo termina.
- **A recusa compara o estado, não a versão.** Se dois comandos rodarem a mesma execução por muito tempo, um pode encontrar o mesmo estado em outra volta do ciclo. Impedir dois comandos na mesma execução fica para o comando `resume`.
- **O jar cresce de cerca de 10 para 26 MB,** quase tudo do driver, que traz código nativo para vários sistemas.
- **Queda de energia não foi testada.** O banco está configurado para confirmar a gravação só depois de ela chegar ao disco, mas isso depende também do sistema e do disco.
