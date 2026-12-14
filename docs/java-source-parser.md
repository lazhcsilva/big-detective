# 3.5 • Interpretação sintática por arquivo

[JavaSourceParser](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaSourceParser.java) usa JavaParser 3.27.1 para interpretar as unidades do [leitor Git](revision-sources.md). Cada unidade carrega o nível Java do módulo descoberto na revisão. O construtor anterior de quatro argumentos mantém o nível desconhecido.

## Consumo interno

O serviço que coordena a indexação poderá ligar o leitor ao parser desta forma.

```java
var report = reader.read(request, batch ->
        parser.parseBatch(indexId, batch, consumer));
```

O consumidor recebe um resultado por arquivo na ordem do lote. A execução continua provisória até a conclusão da leitura. Uma falha do consumidor ou um cancelamento interrompe a operação. O parser não publica índices nem grava dados.

| Resultado | Significado |
| --- | --- |
| Parsed | Árvore CompilationUnit válida para o nível escolhido, FileId, nível Java e SHA-256 dos bytes originais |
| JAVA_LEVEL_UNKNOWN | Nível ausente ou inconclusivo. Confirme o nível na configuração do módulo |
| UNSUPPORTED_JAVA | Nível fora de 8, 11, 17 e 21 recebido diretamente na unidade |
| PARSE_ERROR | Erro léxico, sintático ou recurso incompatível com o nível escolhido. A árvore parcial é descartada |
| PARSER_FAILURE | Falha interna do parser. O consumidor pode registrar o aviso e seguir com a próxima unidade |

Cada arquivo usa uma configuração independente com tabulação de largura 1. A versão do JDK do backend não substitui a versão do módulo. O parser trabalha sobre o texto já decodificado, sem executar builds ou resolver dependências.

O aviso contém o identificador do arquivo e o primeiro intervalo válido informado pelo JavaParser, quando disponível. O intervalo pode estar ausente. Nenhum aviso inclui mensagens brutas ou fragmentos do arquivo. A AST pode conter dados privados. Extraia os metadados necessários durante a chamada do consumidor e descarte a árvore sem serializá-la ou registrá-la em logs.

## Verificação

Os [testes](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaSourceParserTest.java) cobrem níveis de linguagem, coordenadas com tabulação e CRLF, isolamento de erros, cancelamento e falhas do consumidor. Execute na pasta backend com JDK 21 e dependências em cache.

```bash
./gradlew test --offline --tests '*JavaSourceParserTest' --tests '*GitRevisionSourcesTest'
```

A [etapa 3.6](java-types.md) usa as árvores válidas para extrair tipos e interfaces. A interpretação sintática por si só não comprova que o projeto compila.
