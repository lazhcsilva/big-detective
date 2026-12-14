# 3.4 • Identidade e localização das declarações

O [modelo de símbolos](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceSymbols.java) recebe os metadados de ProjectDiscovery.Source pelo método FileId.from(indexId, source). O chamador deve fornecer o identificador da execução vinculada à revisão. Identidades de execuções diferentes são distintas mesmo quando o código é igual.

| Identidade | Componentes |
| --- | --- |
| ModuleId | UUID do índice e caminho do módulo, com ponto para a raiz |
| FileId | Módulo, MAIN ou TEST e caminho relativo ao projeto |
| TypeId | Arquivo e nome binário qualificado |
| MethodId | Tipo proprietário e assinatura ou posição provisória |

Para o tipo aninhado com.loja.Pedido.Item, TypeDeclaration guarda a forma qualificada e TypeId usa com.loja.Pedido$Item. A declaração também indica classe, interface, enum, record ou anotação. A localização fica em SourceRange. Linhas e colunas começam em 1 e ambas as extremidades são inclusivas. O adaptador do parser deverá contar colunas em UTF-16, tabulação com largura 1 e CRLF como uma quebra. O corpo, quando presente, deve estar contido na declaração.

## Como identificar uma sobrecarga

No módulo negocio, buscar(Long) e buscar(String) têm assinaturas diferentes. Um método buscar(Long) em legado pode apresentar a mesma assinatura canônica exibida ao usuário. Para comparar identidades, use MethodId, que inclui arquivo, módulo e índice.

- Parameter conserva o tipo declarado. O chamador deve fornecer o tipo qualificado com apagamento comprovado, incluindo as dimensões dos arrays. Varargs com reticências são normalizados para array.
- A ordem dos parâmetros participa da assinatura. Retorno, nomes dos parâmetros e modificadores ficam fora da identidade. Construtores usam `<init>`.
- Se algum tipo estiver pendente, passe null em erasedType. A chave provisória combina o proprietário com linha e coluna iniciais. canonicalSignature() fica vazia. A posição pode mudar se o arquivo for editado.

## Resolução

[MethodResolution](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/MethodResolution.java) valida os candidatos no mesmo índice e exige um código de motivo. RESOLVED requer uma declaração com assinatura canônica. POSSIBLE mantém um ou mais candidatos distintos. UNRESOLVED não cria destino fictício. OBSERVED pertence às evidências da investigação e será associado à pilha separadamente.

A camada de domínio valida a estrutura dos dados. A [etapa 3.5](java-source-parser.md) integra o JavaParser. A extração e a comprovação semântica dos tipos e dos destinos virão nas etapas seguintes.

Execute os [testes de domínio](../backend/src/test/java/br/com/bugdetective/sourceindex/SourceSymbolsTest.java) em backend com JDK 21 e dependências em cache.

```bash
./gradlew test --offline --tests '*SourceSymbolsTest'
```
