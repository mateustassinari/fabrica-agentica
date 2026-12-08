# ADR 3: Constituição da fábrica, com cada regra verificada por mecanismo

**Status:** Aceita em 8/12/2026

## Contexto

A Fábrica roda código escrito por um modelo de linguagem. O modelo erra, e pode ser induzido a errar: um README, uma dependência ou uma mensagem de erro podem trazer instruções escondidas (injeção de prompt). Algumas coisas não podem acontecer em nenhuma circunstância, como acessar a rede, ler credenciais, mexer nos testes que avaliam o próprio trabalho ou fazer merge.

Características que pesam na escolha:

- **Pedido no prompt não é garantia.** O modelo pode ignorar uma instrução; uma permissão que não existe, ele não consegue usar.
- **Cada regra tem um mecanismo diferente.** Dependência entre pacotes se verifica com ArchUnit; "sem rede" só se prova subindo o container; "sem merge" depende do que o token permite.
- **No começo só existem implementações falsas** (fakes) das portas. Regras sobre o container, o Git ou a telemetria reais só podem ser testadas quando os adaptadores reais existirem.
- **As regras também valem para o experimento:** mudar uma regra no meio das rodadas muda o que está sendo medido.

## Decisão

**A constituição é uma lista curta de artigos, e cada artigo é verificado por um mecanismo: teste, permissão ou configuração.**

| Art. | Regra | Mecanismo |
| --- | --- | --- |
| F1 | Domínio não depende de adaptadores nem SDKs | ArchUnit |
| F2 | Nenhum SDK de modelo fora do `ModelPort` | ArchUnit |
| F3 | Nenhuma chamada a modelo dentro de transação de banco | ArchUnit e teste |
| F4 | Tempo vem de um `Clock` injetado | ArchUnit |
| F5 | Toda ação do agente passa pelo `SandboxPort` | ArchUnit |
| F6 | Sandbox sem rede e sem credenciais; build offline com cache só leitura | Teste de integração com o container real |
| F7 | Caminhos protegidos não são editáveis pelo agente | Verificador recusa o diff e hook |
| F8 | Aprovação humana vale só para o hash aprovado | Teste de propriedade |
| F9 | Telemetria só do orquestrador, com redação | ArchUnit e teste |
| F10 | Nenhum merge automático | Porta sem operação de merge e token sem permissão |
| F11 | O código da fábrica não conhece o domínio dos alvos | Teste que procura termos dos alvos no código-fonte |

Regras que valem para a lista inteira:

- **Cada artigo é um teste com o número no nome** (ex.: `F2_noModelSdkOutsideModelPort`), para ligar a regra à verificação.
- **Os caminhos protegidos ficam num arquivo de configuração,** lido pelo Verificador durante a execução, porque a lista muda de um alvo para outro. Os testes leem o mesmo arquivo.
- **Um `CONSTITUTION.md` mostra o status de cada artigo:** verificado, ou pendente até o adaptador real existir. Nada aparece como garantido antes de ter um teste que prove.
- **Mudar a constituição exige um ADR novo,** que substitui este. Durante o experimento, a configuração é congelada com um hash registrado; uma mudança de regra fica fora das rodadas já feitas.

## Alternativas consideradas

**Toda a constituição num arquivo declarativo**, lido pelos testes e pelo orquestrador. Uma fonte só para tudo. Mas as regras de dependência entre pacotes continuam sendo código de ArchUnit de qualquer jeito; o arquivo ficaria só como uma lista duplicada.

**Só documento.** Mais simples, mas depende de o modelo e de quem revisa lembrarem das regras. Contraria o princípio de bloquear por mecanismo.

**Regras como instrução no prompt de cada papel.** Útil como reforço, nunca como garantia: um texto injetado no contexto pode contradizer a instrução.

## Consequências

Positivas:

- Uma violação quebra o build ou é recusada na execução, em vez de depender de revisão.
- Em uma conversa sobre o projeto, cada regra aponta para o teste que a garante.
- O F11 sustenta a afirmação de que a Fábrica é genérica: nada no código foi ajustado para as tarefas do experimento.

Negativas e limites aceitos:

- **Parte das regras fica pendente no início.** O F6 e o teste real do F7 só existem quando o sandbox em container existir; até lá, o `CONSTITUTION.md` diz isso.
- **Um teste pode cobrir um artigo só em parte** sem ninguém perceber. Mutation testing nos testes da constituição reduz esse risco.
- **A lista de termos do F11 precisa ser mantida** quando um alvo novo entrar.
