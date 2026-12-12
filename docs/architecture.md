# Arquitetura ao final da Fase 1

O backend usa Java 21, Spring Boot 3.5.12 e Gradle 8.14.3. A linha 3.5 foi escolhida para integrar o BOM do Spring AI 1.1.3. Os módulos compartilham o processo. Crie domínio, casos de uso e adaptadores em cada pacote conforme surgir comportamento real.

- project e investigation gerenciam projetos, versões e investigações. A migração V1 cria essas três tabelas com chaves estrangeiras.
- stacktrace valida e armazena texto tratado. A interpretação e o grafo ficam para as fases 2 e 3. O cadastro Git já usa JGit para validar referências locais.
- evidence, hypothesis e report vão registrar referências verificáveis e separar observações de inferências.
- intelligence reserva a integração com Ollama e OpenAI. Os clientes estão no classpath, sem provedores configurados ou envio de código.
- security permite saúde, documentação, token e rotas de negócio explicitamente listadas. A aplicação é local, sem login, com CSRF nas escritas e bloqueio das demais rotas.
- dashboard usa JdbcClient em uma consulta PostgreSQL para obter os indicadores e os cinco casos recentes sem carregar anexos.

React 19 usa React Router, TanStack Query, React Hook Form e Zod. O cliente HTTP centraliza CSRF e ProblemDetail. O dashboard utiliza CSS para o gráfico. Monaco e React Flow permanecem disponíveis para as próximas fases.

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
