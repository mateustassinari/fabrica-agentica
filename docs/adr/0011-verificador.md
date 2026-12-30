# ADR 11: O Verificador confere em uma cópia limpa e tem três respostas

**Status:** Aceita em 30/12/2026

## Contexto

Quando um agente termina, os testes rápidos passaram na pasta em que ele trabalhou. Isso não basta: os testes de integração não rodaram, a pasta pode ter arquivos que não fazem parte da entrega, e os testes que passaram podem ter sido mudados por ele.

Características que pesam na escolha:

- **O resultado precisa ser do código, e não da pasta.** Um arquivo esquecido não pode ajudar nem atrapalhar.
- **O agente não pode afrouxar a prova.** Um teste antigo que falha é um aviso, e a saída fácil é mudar o teste.
- **Uma falha da máquina não é erro do agente.** O banco dos testes sobe em Docker, e às vezes ele não responde. No experimento, contar isso contra o agente mudaria a conclusão.

## Decisão

**O Verificador monta a entrega em uma cópia nova do alvo, roda o build completo e responde: aprovado, reprovado ou não deu para verificar. Ele não usa IA.**

| Situação | Resposta |
| --- | --- |
| Caminho protegido alterado | Reprovado, sem rodar o build |
| Teste que já existia perdeu ou mudou uma linha | Reprovado, sem rodar o build |
| Nenhum arquivo mudou | Reprovado |
| O código não compila, um teste falha ou o tempo acaba | Reprovado |
| Docker, download ou memória da máquina falha | Roda de novo, em outra cópia, até 2 vezes. Se continuar, não deu para verificar |
| Build completo verde | Aprovado |

- **Nos testes antigos, o agente pode acrescentar, mas não mudar nem apagar.** Um teste novo ao lado dos parecidos é o que uma pessoa faria.
- **Se um arquivo de teste antigo ganhou linhas, há um segundo build,** com o código novo e os testes antigos do jeito que eram. Uma linha a mais basta para desligar um teste, como um `@Disabled` em cima dele. O mesmo vale quando entra um arquivo de configuração de testes.
- **O build não reaproveita resultado do build do agente:** roda sem cache de build e sem daemon.
- **Uma falha só é da máquina se a mensagem estiver em uma lista curta e fixa.** Na dúvida, o vermelho é do código.
- **Roda sozinho no fim do `fabrica solo`.** O comando `fabrica verify` confere de novo um trabalho guardado, sem gastar tokens, e nenhuma verificação apaga a anterior.
- **O resultado não volta para o agente sozinho,** como define o [ADR 10](0010-agente-sozinho.md).

## Alternativas consideradas

**Rodar o build na pasta do agente.** Mais rápido, mas o resultado dependeria do que sobrou nela.

**Proibir qualquer mudança em arquivo de teste antigo.** Regra mais simples e sem segundo build, mas obrigaria o agente a criar arquivos novos para testes que cabem nos que já existem.

**Aceitar mudança em teste antigo com justificativa.** Alguém teria que julgar a justificativa, e o Verificador deixaria de ser só código.

**Contar toda falha como reprovação.** Mais simples, mas um Docker parado viraria erro do agente.

## Consequências

Positivas:

- O mesmo resultado sai em qualquer pasta, e um trabalho antigo pode ser conferido de novo.
- Cada reprovação traz o motivo, e a saída de cada build fica guardada.

Negativas e limites aceitos:

- **Aprovado não quer dizer que a spec foi cumprida.** Os testes novos são do próprio agente. No experimento, quem confere a spec são os testes escondidos.
- **Uma tarefa que muda uma regra antiga pode precisar mudar um teste antigo,** e seria reprovada. Uma tarefa assim precisa dizer isso na spec e ajustar o teste antes de começar.
- **A análise de segurança do [ADR 9](0009-revisor-de-seguranca.md) ainda não roda aqui.** Ela entra depois.
- **O build roda código do agente sem isolamento.** A chave da API não passa para ele, mas os arquivos da máquina ficam ao alcance até existir o sandbox.
- **Um teste pode imitar a mensagem de uma falha da máquina.** O ganho dele é um "não deu para verificar", nunca uma aprovação.
