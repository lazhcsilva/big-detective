# Investigações • etapa 1.6

A base é /api/v1/investigations. Use o id devolvido pela API de versões como projectVersionId. Nas escritas, envie o cookie de sessão e o cabeçalho obtido em GET /api/v1/csrf conforme o [guia de projetos](projects.md).

| Método | Caminho relativo | Resultado |
| --- | --- | --- |
| POST | base | 201 com Location e status CREATED |
| GET | base | 200 com items, total, page e size |
| GET | /{id} | 200 com os dados da investigação |
| PUT | /{id} | 200 com os dados editados |
| PATCH | /{id}/status | 200 com o novo estado |
| DELETE | /{id} | 204 após arquivamento lógico |

## Cadastro

Substitua o UUID do exemplo por uma versão existente de um projeto ativo.

```json
{
  "projectVersionId": "f8407aca-3ccb-4c39-83a0-77ed2349a699",
  "title": "Pedido não finalizado",
  "description": "O erro ocorre ao aplicar desconto.",
  "expectedBehavior": "Concluir o pedido",
  "observedBehavior": "Mensagem de falha ao salvar"
}
```

Título (até 240 caracteres), descrição e versão são obrigatórios. PUT substitui os quatro campos de texto. Omitir um comportamento opcional limpa seu conteúdo. A versão e a data de criação são imutáveis. O estado só muda pelo PATCH.

## Ciclo de vida

Envie, por exemplo, `{"status":"IN_PROGRESS"}`. CREATED permite IN_PROGRESS ou CANCELLED. IN_PROGRESS permite COMPLETED ou CANCELLED. Estados finais não aceitam edição nem reabertura. Conclusão não implica causa confirmada.

Cancelar mantém o registro visível. DELETE arquiva qualquer investigação de projeto ativo, preserva a linha e a remove das consultas. Projetos arquivados mantêm o histórico de investigações disponível para leitura, sem permitir novas gravações. Esta etapa guarda o estado atual, sem trilha de eventos.

## Consulta e validação

Combine projectId, projectVersionId e status na query. Exemplo: GET /api/v1/investigations?status=CREATED&page=0&size=20. A ordem é de criação decrescente, com desempate pelo UUID. A página começa em zero e aceita de 1 a 100 itens.

Entrada inválida retorna 400. Falta de CSRF nas escritas retorna 403. Versão ou investigação ausente retorna 404. Transição indevida, edição de registro encerrado ou gravação em projeto arquivado retorna 422.

A V3 acrescenta archived_at e um índice parcial para histórico. Flyway aplica a migração ao iniciar o backend. Consulte o [guia de stack traces](stack-traces.md) para anexar e consultar exceções.
