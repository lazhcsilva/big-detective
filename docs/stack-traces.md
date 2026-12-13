# Stack traces • etapa 1.7

A partir da V4, cada investigação pode ter zero ou mais anexos. A base é `/api/v1/investigations/{investigationId}/stack-traces`.

| Método | Caminho relativo | Resultado |
| --- | --- | --- |
| POST | base | 201 com Location e metadados |
| GET | base?page=0&size=20 | items, total, page e size. Até 100 itens por página, mais recentes primeiro |
| GET | /{id} | Metadados e content com Cache-Control no-store |

Use o cookie e o cabeçalho CSRF conforme o [guia de projetos](projects.md). Envie texto UTF-8 puro com Content-Type text/plain, sem JSON e sem multipart. Exemplo fictício de corpo:

```text
java.lang.IllegalStateException: pedido inválido
    at exemplo.PedidoService.finalizar(PedidoService.java:42)
Caused by: java.lang.IllegalArgumentException: produto ausente
    at exemplo.Item.validar(Item.java:18)
```

Os metadados incluem id, investigationId, createdAt e redacted. O envio mantém espaços, tabulações, linhas em branco e quebras LF e CRLF. A interpretação estruturada está prevista para a Fase 2.

## Privacidade e retenção

Revise e remova dados sensíveis antes do envio. O filtro substitui por *** linhas com padrões conhecidos de credenciais, tokens, cookies e URLs com credenciais. A marca redacted indica substituição. O filtro é heurístico e não garante remoção de todos os segredos ou dados pessoais. Blocos com cabeçalho de chave privada PEM são rejeitados. O texto tratado fica no PostgreSQL sem expiração automática. Não há rota de exclusão de anexos nesta etapa.

A API é local e não exige login. Só anexe material autorizado. Não exponha o serviço na rede. O conteúdo não é enviado a provedores de IA.

## Limites e estados

O servidor lê até 262145 bytes para detectar conteúdo acima de 256 KiB (413). Texto vazio, apenas espaços, NUL, UTF-8 inválido e cabeçalho de chave privada retornam 422. Tipo de mídia incompatível retorna 415 e ausência de CSRF na escrita retorna 403.

Somente CREATED e IN_PROGRESS em projeto ativo aceitam anexos. Investigações encerradas e projetos arquivados permitem consulta, com 422 para nova gravação. Arquivar a investigação preserva os registros e bloqueia seu acesso (404). Um anexo consultado por outra investigação também retorna 404.

## Interpretação planejada

A [especificação da etapa 2.1](stack-trace-interpreter.md) define o resultado esperado e os exemplos para os testes do interpretador Java.

Consulte também o [histórico das interpretações da etapa 2.9](analysis-persistence.md).

## API REST

Consulte as [operações de interpretação, histórico, filtros e leitura de código](analysis-api.md).

A [interface de análises da etapa 2.11](analysis-ui.md) integra a interpretação aos detalhes da investigação.
