# ADR 4: Dois alvos, com uma cópia isolada por execução

**Status:** Aceita em 16/12/2026

## Contexto

A Fábrica compara um agente único com vários agentes de papéis separados. A resposta pode depender do tipo de projeto: começar um sistema do zero é diferente de mexer em um que já existe. Por isso, o experimento precisa dos dois casos.

Características que pesam na escolha:

- **Só uma diferença entre os alvos.** Se a tecnologia também mudar, não dá para saber o que causou o resultado.
- **O agente não pode ver a resposta.** A segunda tarefa do sistema novo começa com a primeira já resolvida por uma pessoa. Essa solução de referência fica no histórico do Git, e parte dos testes que avaliam o resultado é escondida (hold-out).
- **Toda repetição começa igual:** os mesmos arquivos, nas mesmas versões.
- **O agente não acrescenta dependência.** O que as tarefas precisam já tem de estar no ponto de partida.

## Decisão

**O experimento usa dois alvos, e cada execução trabalha em uma cópia só do alvo, sem histórico.**

| Alvo | O que é | Onde fica | Tarefas |
| --- | --- | --- | --- |
| **Rastreio** | Sistema novo, de envio e rastreio de encomendas | `targets/parcel-tracking`, neste repositório | R1, R2 e R3 |
| **Catálogo** | Módulo de um sistema que já existe | Repositório [`ingressos`](https://github.com/mateustassinari/ingressos) | C1, C2 e C3 |

- **O Rastreio é um projeto Gradle independente.** Tem build, wrapper e CI próprios e não entra no build da Fábrica.
- **Os dois alvos usam a mesma tecnologia e as mesmas verificações:** Java 25, Spring Boot, JPA, Flyway e Postgres, com Error Prone, NullAway e as mesmas regras de arquitetura. Uma delas exige que o tempo venha de um `Clock` injetado.
- **Cada tarefa começa de uma revisão fixa,** marcada com uma tag no Rastreio (`r1-start`, `r2-start` e `r3-start`) e com um commit anotado no Catálogo.
- **A execução recebe uma cópia exportada dessa revisão,** em um repositório Git novo, com um commit só e sem remoto. No Rastreio, a cópia traz apenas a pasta do alvo.
- **Os arquivos do Rastreio não citam a Fábrica nem o experimento,** porque o agente lê tudo o que está na cópia.
- **Uma pessoa escreve as specs, as soluções de referência e os testes escondidos.** Se um modelo escrevesse, o experimento mediria a IA contra o próprio estilo.
- **Os testes escondidos e as soluções de referência ficam fora do repositório público até o fim do experimento.** O hash dos testes escondidos é publicado antes da primeira rodada. No fim, com os arquivos publicados, qualquer pessoa confere que eles não mudaram depois dos resultados.

## Alternativas consideradas

**Um alvo só.** Metade do trabalho de preparação. Mas a conclusão valeria para um tipo de projeto, e a pergunta é em que condições separar papéis compensa.

**Rastreio em um repositório próprio.** Mostra a Fábrica trabalhando em um repositório externo, o que o Catálogo já mostra. Em troca, seriam mais um repositório para manter e um experimento espalhado em dois lugares. E não dispensaria a cópia isolada: um clone com as tags também entrega as soluções de referência.

**Entregar um clone ao agente.** É o mais simples, mas o histórico e as tags trazem as respostas. Um clone raso resolve o histórico, mas traz o repositório inteiro da Fábrica e o endereço do remoto.

**Tecnologia mais simples no Rastreio,** com JDBC ou dados em memória. Menos código em um sistema pequeno. Mas a tecnologia viraria uma segunda diferença entre os alvos, e sem banco não há como testar a unicidade do código de rastreio em postagens simultâneas.

**Publicar os testes escondidos desde o início.** Mais transparente à primeira vista, mas um agente com acesso à internet poderia encontrá-los. O hash dá a mesma garantia sem esse risco.

## Consequências

Positivas:

- A diferença medida entre os alvos é "novo ou existente", e não a tecnologia.
- Sem histórico nem tag na pasta de trabalho, o isolamento é verificável por teste.
- A Fábrica, o sistema novo e os resultados ficam em um lugar só.

Negativas e limites aceitos:

- **A cópia não impede o acesso à internet.** Quem garante isso é o sandbox sem rede (F6 da [constituição](../../CONSTITUTION.md)), ainda pendente. Rodadas feitas antes dele precisam declarar esse limite.
- **O `RepoPort` precisa mudar:** hoje ele recebe repositório e revisão, e terá de aceitar uma subpasta. A mudança entra com o adaptador real do Git.
- **A configuração de build fica repetida** entre a Fábrica e o Rastreio. É o preço de a cópia funcionar sozinha.
- **Os testes escondidos dependem de uma cópia de segurança** fora do repositório até serem publicados.
- **Rastreio de encomendas é um domínio comum em exemplos.** O modelo pode conhecê-lo melhor que o Catálogo, o que favorece o sistema novo. Entra como limite na leitura dos resultados.
