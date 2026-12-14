# Arquitetura • versão 0.2.0

O backend usa Java 21, Spring Boot 3.5.12 e Gradle 8.14.3. A linha 3.5 foi escolhida para integrar o BOM do Spring AI 1.1.3. Os módulos compartilham o processo. Crie domínio, casos de uso e adaptadores em cada pacote conforme surgir comportamento real.

- project e investigation gerenciam projetos, versões e investigações. A migração V1 cria essas três tabelas com chaves estrangeiras.
- stacktrace valida e armazena texto tratado. O parser interpreta o anexo, classifica os frames e preserva o histórico. O grafo de chamadas fica para a Fase 3. O cadastro Git já usa JGit para validar referências locais.
- evidence, hypothesis e report vão registrar referências verificáveis e separar observações de inferências.
- intelligence reserva a integração com Ollama e OpenAI. Os clientes estão no classpath, sem provedores configurados ou envio de código.
- security permite saúde, documentação, token e rotas de negócio explicitamente listadas. A aplicação é local, sem login, com CSRF nas escritas e bloqueio das demais rotas.
- dashboard usa JdbcClient em uma consulta PostgreSQL para obter os indicadores e os cinco casos recentes sem carregar anexos.

React 19 usa React Router, TanStack Query, React Hook Form e Zod. O cliente HTTP centraliza CSRF e ProblemDetail. O dashboard utiliza CSS para o gráfico. Monaco carrega localmente sob demanda em modo de leitura. React Flow permanece reservado para o grafo.

Acesso ao código investigado deve ser somente leitura e limitado a diretórios autorizados. Não execute scripts dos projetos analisados. Lucene, pgvector e Tree-sitter ficam para etapas futuras.

## Domínio e persistência da fase 1

Project, ProjectVersion e Investigation são records Java. Os adaptadores usam entidades JPA e MapStruct. Os relacionamentos usam UUIDs com chaves estrangeiras, sem carregamento automático de coleções. Ao criar registros relacionados, persista primeiro o projeto, depois a versão e por último a investigação.

O arquivamento de Project preserva o histórico. O caminho pode estar ausente em registros antigos e não concede autorização de leitura. Os casos de uso devem fornecer updatedAt a cada alteração. A revisão é única por projeto. InvestigationStatus é persistido pelo nome e limitado pela migração V2.

Antes de aplicar V2 a uma base existente, confira revisões e descrições vazias e estados fora da lista permitida. A migração rejeita esses registros sem tentar corrigir seu significado. O build do backend usa Docker para testar PostgreSQL 17 com Testcontainers.

## Erros da API MVC

GlobalExceptionHandler converte exceções em ProblemDetail (application/problem+json). O cliente deve usar status e, quando disponível, errors com pares field e message. Os textos são destinados à exibição em português brasileiro.

| HTTP | Origem |
| --- | --- |
| 400 | Corpo inválido ou falha de validação do DTO com @Valid |
| 404 | ResourceNotFoundException |
| 409 | ConflictException ou DataIntegrityViolationException |
| 422 | BusinessException para violações de regras do domínio |
| 500 | Falha inesperada |

As mensagens de exceções próprias são públicas. Use textos controlados sem SQL, caminhos locais, credenciais ou conteúdo enviado pelo usuário. Exceções inesperadas recebem uma mensagem genérica. Erros produzidos diretamente nos filtros de segurança ficam fora do tratamento MVC.

## Análise de stack traces

O parser 1.4.0 recebe o texto tratado. StackFrameClassifier aplica os pacotes do projeto e FrameRelevanceEvaluator registra os motivos da prioridade. FrameInspectionService consulta os objetos da revisão Git local pelo JGit sem executar o projeto. StackTraceAnalysisService verifica o contexto antes de salvar o resultado em transação. A leitura Git fica fora da transação de gravação.

O histórico usa JdbcTemplate e conserva versões, pacotes, frames e avisos. A API de código revalida o projeto, o escopo atual e a referência salva. Somente RESOLVED pode fornecer conteúdo. A tela React consulta detalhes e páginas separadamente. Consulte [persistência](analysis-persistence.md), [resolução](source-resolution.md) e [API](analysis-api.md).

## Evolução planejada • Fase 3

O [contrato de indexação](source-index.md) separa o catálogo de símbolos por revisão do grafo de chamadas. O módulo proposto sourceindex dependerá da leitura autorizada de sourcecode. O grafo associará pontos de chamada aos símbolos e conservará a origem das evidências da pilha. Consulte o [plano de implementação](phase-three.md). A etapa 3.1 acrescenta exemplos e testes, sem mudar o esquema ou a API.
