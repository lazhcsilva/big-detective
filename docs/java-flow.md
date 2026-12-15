# 3.9 • Condições e exceções

[JavaFlowExtractor](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaFlowExtractor.java) consome uma árvore válida do parser. O resultado [SourceFlow](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceFlow.java) conserva o catálogo da [etapa 3.8](java-attributes.md) e registra as regiões de cada método ou construtor com corpo explícito. Ele guarda intervalos e categorias, sem copiar condições, literais ou mensagens de exceção.

## Consultar o contexto

Use `flow.surrounding(methodId, location)` com a identidade do método e o intervalo completo da expressão no arquivo correspondente. As regiões retornadas vão da estrutura externa até a interna. As colunas são inclusivas e distinguem chamadas na mesma linha. Um resultado vazio também pode significar que o método ou a posição são incompatíveis.

| Campo | Significado |
| --- | --- |
| kind | Estrutura, como IF, TRY, THROW ou LAMBDA |
| part | Parte da estrutura, como CONDITION, THEN, ELSE ou BODY |
| construct | Intervalo da estrutura inteira |
| range | Intervalo específico da parte consultada |
| guard | Intervalo associado, quando disponível. Pode representar a condição, o seletor, o iterável ou o parâmetro de catch |

Em `if (a() && b()) salvar(); else cancelar();`, as duas primeiras chamadas pertencem à condição. A segunda também está à direita do operador de curto-circuito. As duas últimas pertencem a ramos distintos ligados ao mesmo intervalo de condição.

Na [amostra PedidoService](../backend/src/test/resources/source-index/negocio/src/main/java/com/loja/PedidoService.java), o lançamento na linha 13 pertence ao ramo THEN da condição da linha 12. As chamadas da linha 15 pertencem ao return seguinte. A recursão na linha 31 está dentro de outro if.

## Limites da interpretação

- A análise descreve aninhamento sintático. Não avalia condições, alcançabilidade, propagação de exceções ou continuidade entre ramos de switch.
- Em do-while a condição aparece após o corpo. Em switch com when, o seletor e a condição do case têm intervalos próprios.
- Lambdas marcam um contexto de execução diferida. A referência a método recebe essa marca quando consultada pelo intervalo completo. A avaliação de seu receptor permanece no contexto externo.
- Os membros de classes locais e anônimas ficam fora do método que as contém. A [etapa 3.10](java-calls.md) cataloga os pontos de chamada para consultar essas regiões.

## Testes

Na pasta backend com Java 21 e dependências em cache, execute a [suíte de fluxo](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaFlowExtractorTest.java).

```bash
./gradlew test --offline --tests '*JavaFlowExtractorTest'
```
