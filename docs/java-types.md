# 3.6 • Tipos e interfaces

[JavaTypeExtractor](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaTypeExtractor.java) recebe um resultado Parsed da [etapa 3.5](java-source-parser.md). O consumidor do lote pode chamar extractor.extract(parsed) antes de liberar a árvore. Resultados Warning continuam no fluxo de diagnóstico.

[SourceTypes](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceTypes.java) conserva o FileId da execução, o pacote, as importações e os tipos em ordem de declaração. O pacote padrão é representado pela string vazia. Cada importação possui intervalo e atributos independentes para static e curinga. Um arquivo sem tipos pode conter apenas metadados de pacote.

## Identidade

| Declaração | Nome qualificado | Nome binário |
| --- | --- | --- |
| Classe externa | loja.Pedido | loja.Pedido |
| Interface membro | loja.Pedido.Item | loja.Pedido$Item |
| Classe membro da interface | loja.Pedido.Item.Chave | loja.Pedido$Item$Chave |

O campo enclosing aponta para a identidade do tipo imediatamente externo. Compare TypeId para distinguir declarações homônimas em módulos ou arquivos diferentes. Classes locais, anônimas e seus membros ficam em localTypes com intervalo e nome quando disponível. O extrator evita presumir a numeração gerada pelo compilador.

## Relações explícitas

Para uma classe que declara extends Base<Long> implements Api, o resultado conserva duas relações, EXTENDS com Base<Long> e IMPLEMENTS com Api. Interfaces podem estender várias interfaces. Enums e records podem declarar implementações. Os intervalos referem-se ao texto da referência no arquivo atual.

O extrator não procura classes no classpath, não deduz superclasses implícitas e não decide qual implementação será chamada. Os nomes declarados ainda precisam de resolução semântica. Os metadados não retêm a AST, corpos, comentários ou valores de anotações.

## Testes

Execute na pasta backend com JDK 21 e cache Gradle disponível.

```bash
./gradlew test --offline --tests '*JavaTypeExtractorTest'
```

A [suíte](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaTypeExtractorTest.java) inclui um lote com dois módulos, tipos aninhados, declarações locais, imports, herança genérica e proteção dos metadados. A [etapa 3.7](java-methods.md) usa os tipos identificados para extrair métodos e construtores.
