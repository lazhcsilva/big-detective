# 3.10 • Pontos de chamada

[JavaCallExtractor](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaCallExtractor.java) recebe uma unidade Parsed e acompanha a travessia de [fluxo da 3.9](java-flow.md). O resultado [SourceCalls](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceCalls.java) permite consultar sites() e surrounding(id) durante o processamento da unidade.

## Identidade e posição

Cada ponto usa o MethodId de origem e o intervalo completo da expressão, com linhas e colunas inclusivas. A origem inclui índice, módulo, escopo e caminho. O vínculo enclosing identifica a expressão de chamada externa mais próxima. A ordem de visita é estrutural e não determina a sequência de execução.

Na [amostra PedidoService](../backend/src/test/resources/source-index/negocio/src/main/java/com/loja/PedidoService.java), a expressão da linha 15 fornece dois pontos.

| Início | Nome | Receptor | Aridade | Contexto |
| --- | --- | --- | --- | --- |
| 15:16 | processar | pagamento | 1 | return |
| 15:36 | buscar | implícito | 1 | argumento de processar dentro do return |

Em `source().next().save()`, as três chamadas começam na mesma coluna. Os finais diferentes preservam a identidade. O intervalo do receptor de save corresponde à chamada next.

## Interpretação

- O catálogo inclui invocações em corpos de métodos e construtores explícitos, inclusive new, this e super. Inicializadores de campos e membros de classes locais ou anônimas ficam fora desse escopo.
- Os argumentos preservam ordem, intervalo e tipo quando reconhecido por literal, cast ou criação de objeto. Outros tipos ficam pendentes. Valores literais e expressões completas não são armazenados.
- Um receptor simples ou qualificado conserva os identificadores. Um receptor calculado conserva a posição. Os imports estáticos ficam no catálogo de tipos. O nome isolado não confirma destino, acesso estático nem origem interna ou externa. A [etapa 3.11](java-symbol-resolution.md) avalia candidatos dentro do escopo autorizado.
- Referências a métodos e construtores têm aridade desconhecida e execução diferida. Em `factory()::run`, a referência é diferida e a chamada factory pertence ao contexto de criação. Chamadas dentro de lambdas registram o intervalo do corpo da lambda mais próxima.
- surrounding(id) recupera condições, blocos e demais regiões da 3.9. A relação de aninhamento não demonstra que a chamada foi executada.

## Validação

Execute na pasta backend com Java 21 e cache Gradle disponível. A [suíte de chamadas](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaCallExtractorTest.java) usa a amostra de negócio e casos sintéticos.

```bash
./gradlew test --offline --tests '*JavaCallExtractorTest' --tests '*JavaFlowExtractorTest'
```
