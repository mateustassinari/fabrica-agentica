# Constituição da Fábrica

Regras que a Fábrica nunca quebra, mesmo quando o modelo erra ou é enganado por injeção de prompt. Cada artigo é verificado por um mecanismo (teste, permissão ou configuração), e não por um pedido no prompt. A decisão está no [ADR 3](docs/adr/0003-constituicao.md).

Os testes ficam em [`ConstitutionTest`](src/test/java/br/com/fabrica/constitution/ConstitutionTest.java), com o número do artigo no nome. Um artigo só aparece como **verificado** quando há um teste que prove a regra inteira.

| Art. | Regra | Como é verificado | Status |
| --- | --- | --- | --- |
| F1 | Domínio não depende de adaptadores nem SDKs | `F1_domainIsPlainJava` (ArchUnit) | Verificado |
| F2 | Nenhum SDK de modelo nem programa de agente fora dos adaptadores de modelo (`ModelPort` e `AgentPort`, [ADR 8](docs/adr/0008-ia-pelo-claude-code.md)) | `F2_noModelSdkOutsideModelPort` e `F2_onlyModelAdaptersImplementTheModelPorts` (ArchUnit) | Verificado |
| F3 | Nenhuma chamada a modelo dentro de transação de banco | `F3_noModelCallInsideTransactionalMethod` e `F3_noModelCallInsideTransactionalClass` (ArchUnit) | Parcial: a regra pega só chamada direta; o teste em execução entra com o adaptador de estado |
| F4 | Tempo vem de um `Clock` injetado | `F4_timeComesFromInjectedClock` (ArchUnit) | Verificado |
| F5 | Toda ação do agente passa pelo `SandboxPort` | `F5_onlyAdaptersRunProcessesOrWriteFiles` (ArchUnit): fora dos adaptadores, ninguém executa processo nem altera arquivo | Parcial: o Claude Code ([ADR 8](docs/adr/0008-ia-pelo-claude-code.md)) edita arquivos e roda comandos direto na pasta de trabalho; passar essas ações pelo sandbox entra com o adaptador do sandbox em container |
| F6 | Sandbox sem rede e sem credenciais; build offline com cache só leitura | Teste de integração com o container real | Pendente: entra com o adaptador do sandbox em container |
| F7 | Caminhos protegidos não são editáveis pelo agente | Lista por alvo em [`config/protected-paths/`](config/protected-paths/); `F7_diffTouchingProtectedPathIsDetected`, `F7_ingressosListProtectsRulesAndEverythingOutsideTheTask`, `F7_parcelTrackingListProtectsRulesAndLeavesTheTaskOpen`, `F7_parcelTrackingAgentsFileShowsTheProtectedPaths` e `F7_verifierRefusesProtectedPathsAndChangedTests`; bloqueio no agente, em `ClaudeCodeAgentTest` | Verificado: o agente é impedido de alterar os caminhos da lista, e o Verificador ([ADR 11](docs/adr/0011-verificador.md)) recusa a entrega se a mudança acontecer por outro meio. Ele também recusa linha mudada ou apagada em teste que já existia |
| F8 | Aprovação humana vale só para o hash aprovado | `F8_approvalStopsCoveringWhenAnyCharacterChanges`: troca, apaga e insere em cada posição do texto | Verificado |
| F9 | Telemetria só do orquestrador, com redação | `F9_openTelemetryOnlyInTelemetryAdapter` (ArchUnit) | Parcial: o teste da redação entra com o adaptador de telemetria |
| F10 | Nenhum merge automático | `F10_portsHaveNoMergeOperation` (ArchUnit) | Parcial: falta o token sem permissão de merge, com o adaptador do GitHub |
| F11 | O código da fábrica não conhece o domínio dos alvos | `F11_factoryCodeHasNoTargetDomainTerms`, com os termos em [`target-terms.txt`](src/test/resources/constitution/target-terms.txt) | Verificado para os termos da lista |

## Regras sobre adaptadores que ainda não existem

F2, F3, F5 e F9 falam de pacotes de adaptadores (`br.com.fabrica.adapter.model`, `.sandbox`, `.telemetry`). Enquanto o pacote não existe, a regra passa sem nada para checar; quando ele aparecer, a regra passa a cobrar sem nenhuma mudança no teste.

## Proteções que ainda faltam

- **Mutation testing nos testes da constituição.** Mostra se um teste deixa passar uma regra quebrada. Entra quando houver a máquina de estados e o Verificador.
- **Hash da configuração do experimento.** Cada execução vai gravar o hash da configuração usada (caminhos protegidos e limites), para mostrar que as regras não mudaram entre as rodadas. Entra com o comando `run`.

## Como mudar

Mudar um artigo exige um ADR novo, que substitui o ADR 3. Mudar a lista de caminhos protegidos de um alvo durante o experimento invalida a comparação com as rodadas já feitas.
