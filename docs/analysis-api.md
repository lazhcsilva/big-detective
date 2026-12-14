# API de interpretação • etapa 2.10

O backend local oferece cinco operações no grupo **Análises de stack traces** do [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). A API usa a mesma sessão e proteção CSRF da Fase 1. Mantenha o servidor restrito ao loopback, pois não existe login.

Base de um anexo existente

```text
/api/v1/investigations/{investigationId}/stack-traces/{stackTraceId}/analyses
```

| Método | Caminho relativo | Resultado |
| --- | --- | --- |
| POST | base | 201 para criação ou 200 para repetição. Retorna id, created e o cabeçalho Location |
| GET | base | Histórico de resumos em ordem decrescente de criação |
| GET | /{analysisId} | summary, deepestCauseLine, exceptions e warnings |
| GET | /{analysisId}/frames | Frames paginados em ordem de leitura |
| GET | /{analysisId}/frames/{frameId}/source | frameId, revision, relativePath, lineNumber e content |

As respostas de sucesso usam Cache-Control no-store. O código Java é devolvido somente na operação de fonte. O detalhe inclui mensagens do anexo tratado. Revise o texto antes de enviá-lo, pois o mascaramento é heurístico.

## Teste pelo Swagger

1. Inicie o backend pelo IntelliJ com PostgreSQL disponível. Em uma investigação aberta de projeto ativo, anexe um exemplo sintético usando a interface existente. Para encontrar os UUIDs, consulte as investigações e os [anexos](stack-traces.md) no Swagger.
2. Execute GET /api/v1/csrf em **Try it out**. Copie somente o valor de token. Mantenha a mesma sessão e o mesmo host.
3. Execute POST na base com os UUIDs e o valor em X-CSRF-TOKEN. Deixe Idempotency-Key vazio na primeira execução. Não há corpo. Copie o id de análise retornado.
4. Execute GET no detalhe. A linha deepestCauseLine identifica o cabeçalho da causa mais profunda registrada na cadeia principal. Quando não existe raiz, a referência é nula. Cada exceção aponta para parentLine e informa sua relação, profundidade e quantidade de frames.
5. Consulte os frames. O id é o ordinal do frame na análise inteira, a partir de 1. Ele permanece estável dentro da análise após filtros ou paginação. position reinicia em cada exceção. Use id, não position ou traceLine, no caminho de fonte.
6. Para uma nova análise, use um UUID novo em Idempotency-Key. Repita a mesma chave em novas tentativas dessa operação. Sem chave, o POST sempre representa a solicitação inicial. O histórico preserva os resultados anteriores.

Exemplo sintético para anexar

```text
java.lang.IllegalStateException: Pedido
    at exemplo.App.main(App.java:8)
Caused by: java.lang.NullPointerException
    at exemplo.Item.validar(Item.java:42)
    ... 1 more
```

Espere duas exceções, três frames e deepestCauseLine igual a 3. O frame de id 3 é reconstruído a partir da linha 2 do anexo. Este exemplo não pressupõe que o projeto contenha os arquivos fictícios.

## Filtros e paginação

Histórico e frames aceitam page a partir de zero e size de 1 a 100. Os padrões são 0 e 20. O formato é items, total, page e size. O total de frames considera os filtros antes de paginar.

Os filtros opcionais dos frames se combinam por interseção. Use category (APPLICATION, JDK, FRAMEWORK, LIBRARY, GENERATED ou UNKNOWN), relevance (HIGH, MEDIUM, LOW ou CONTEXTUAL) e headerLine (linha física do cabeçalho a partir de 1). Exemplo de sufixo

```text
/frames?category=APPLICATION&relevance=HIGH&headerLine=3&page=0&size=20
```

## Fonte e erros

O [classificador](stack-trace-interpreter.md) exige prefixos de pacote configurados para o projeto. Para abrir código, use um frame salvo como RESOLVED e uma revisão Git disponível. O servidor revalida o anexo, a revisão, o frame e a correspondência do caminho relativo sob a [raiz autorizada](source-resolution.md). Um resultado histórico não concede acesso permanente. Não envie caminhos de arquivo.

| HTTP | Significado |
| --- | --- |
| 400 | UUID, filtro, índice ou paginação inválidos |
| 403 | Escrita sem CSRF válido ou operação bloqueada pelo Spring Security |
| 404 | Investigação, anexo, análise ou frame ausente ou fora do escopo |
| 422 | Nova análise bloqueada pelo estado do projeto ou da investigação, ou fonte indisponível |

Erros tratados pela aplicação seguem ProblemDetail. Uma rejeição antes do controller pelo Spring Security pode não ter corpo. Consulte também o [contrato de persistência](analysis-persistence.md).

### Busca de frames na interface • etapa 2.11

GET /{analysisId}/frames também aceita dois parâmetros opcionais. O parâmetro q busca um trecho de classe qualificada e método, sem distinguir maiúsculas de minúsculas, com até 160 caracteres. hideFrameworks=true exclui a categoria FRAMEWORK. O servidor combina essas condições com os filtros anteriores antes de paginar. O id continua sendo o ordinal do frame na análise completa.

## Pilhas sem cabeçalho

No parser 1.1.0, PARTIAL com MISSING_HEADER retorna `exceptions: []`, `exceptionCount: 0` e `deepestCauseLine: null`. A paginação de frames continua disponível. Nesse caso, headerLine identifica a linha do primeiro frame válido. O campo opcional hiddenCount de cada aviso HIDDEN_FRAMES informa a quantidade ocultada pela IDE naquela linha, excluída de frameCount.

## Compatibilidade 0.2.0

As cinco operações usam os mesmos identificadores de investigação e anexo. A versão da aplicação é independente de summary.parserVersion. O valor 1.4.0 identifica novas análises desta entrega. Resultados antigos continuam consultáveis. Para testar a cadeia completa, siga o [roteiro da Fase 2](phase-two-validation.md).
