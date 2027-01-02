# Decisões de arquitetura

Cada decisão importante fica registrada num ADR (*Architecture Decision Record*): o contexto, a decisão, as alternativas consideradas e as consequências. Um ADR aceito não é editado depois; se a decisão mudar, um ADR novo substitui o antigo. Os números seguem a ordem em que os ADRs são escritos.

| Nº | Decisão | Status | Data |
| --- | --- | --- | --- |
| 1 | [Orquestrador em Java 25, com Spring Boot sem web e linha de comando](0001-java-spring-boot-cli.md) | Aceita | 8/12/2026 |
| 2 | [Workflow em código, com o modelo só dentro dos papéis](0002-workflow-em-codigo.md) | Aceita; começo do fluxo alterado pelo ADR 15 | 8/12/2026 |
| 3 | [Constituição da fábrica, com cada regra verificada por mecanismo](0003-constituicao.md) | Aceita | 8/12/2026 |
| 4 | [Dois alvos, com uma cópia isolada por execução](0004-dois-alvos-e-copia-isolada.md) | Aceita; autoria do material alterada pelo ADR 5 | 16/12/2026 |
| 5 | [Material do experimento escrito com IA e revisado por uma pessoa](0005-autoria-do-material-do-experimento.md) | Aceita | 16/12/2026 |
| 6 | [Quando a execução volta, insiste ou para](0006-quando-voltar-insistir-ou-parar.md) | Aceita; passos antes da spec aprovada alterados pelo ADR 15 | 16/12/2026 |
| 7 | [Estado atual e histórico em SQLite, gravados juntos](0007-estado-em-sqlite.md) | Aceita | 17/12/2026 |
| 8 | [A IA trabalha pelo Claude Code, com uma porta separada para texto](0008-ia-pelo-claude-code.md) | Aceita; porta do rascunho da spec alterada pelo ADR 14 | 21/12/2026 |
| 9 | [Revisor de segurança obrigatório, além da análise automática](0009-revisor-de-seguranca.md) | Aceita | 21/12/2026 |
| 10 | [O agente sozinho trabalha com verificação automática, sem papel de correção](0010-agente-sozinho.md) | Aceita; compilação a cada arquivo substituída pelo ADR 13 | 30/12/2026 |
| 11 | [O Verificador confere em uma cópia limpa e tem três respostas](0011-verificador.md) | Aceita | 30/12/2026 |
| 12 | [Uma tentativa só acerta se todos os testes escondidos passarem](0012-rodada-e-testes-escondidos.md) | Aceita | 30/12/2026 |
| 13 | [O projeto é compilado quando o agente termina, e não a cada arquivo](0013-compilar-so-no-fim.md) | Aceita | 30/12/2026 |
| 14 | [O Planner lê o projeto, pergunta uma vez e mostra de onde veio cada regra](0014-planner-pergunta-antes-da-spec.md) | Aceita; limite de tokens alterado pelo ADR 15, e rodada única de perguntas, pelo ADR 16 | 1/1/2027 |
| 15 | [A spec é aprovada antes do plano, e a execução espera pela pessoa sem ficar ligada](0015-spec-aprovada-antes-do-plano.md) | Aceita | 2/1/2027 |
| 16 | [O Planner pode perguntar de novo, e a pessoa decide quando basta](0016-segunda-rodada-de-perguntas.md) | Aceita | 2/1/2027 |
