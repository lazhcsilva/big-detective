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

## Interface de investigações • etapa 1.11

Reinicie o backend após atualizar a etapa 1.11. A página de detalhes usa GET /api/v1/investigations/{id}/context para recuperar projectId, projectName, revision, branch e archived (estado de arquivamento do projeto). Não há migração nova.

1. Em Projetos, registre um projeto e pelo menos uma versão.
2. Em Investigações, escolha Nova investigação. Selecione projeto e versão, informe título e descrição e, se necessário, preencha os comportamentos esperado e observado.
3. Após salvar, use Anexar stack trace para cada exceção. Revise o texto e remova informações sensíveis antes do envio. O anexo é independente do cadastro. A falha no envio não desfaz o caso. O navegador pode normalizar quebras de linha ao colar texto. O histórico mostra a data e indica se houve mascaramento. Abra um anexo para consultar o texto tratado.
4. Use Iniciar para mudar o status manualmente. Concluir ou cancelar impede reabertura, edição e novos anexos. Arquivar remove o caso das consultas. A interface pede confirmação dessas mudanças.
5. Combine busca por título, projeto, versão e status. O parâmetro title pesquisa uma parte literal do título, sem distinguir maiúsculas e minúsculas, antes da paginação. Volte pelo link Investigações para preservar os filtros da URL.

O dashboard permite abrir as investigações recentes pelo título. Contadores e listas são invalidados após alterações. O histórico de projetos arquivados permanece em modo de leitura. A interpretação automática das exceções está prevista para a fase 2.
