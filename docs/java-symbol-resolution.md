# 3.11 • Símbolos e sobrecargas

[JavaSymbolResolver](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaSymbolResolver.java) recebe um ScopeConfig, a unidade Parsed de origem e as unidades disponíveis na mesma revisão. A operação resolve os [pontos da 3.10](java-calls.md) na origem. Ela devolve [SourceResolutions](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceResolutions.java) com o catálogo original, o mapa das chaves declaradas para as canônicas e as decisões por ponto. O chamador usa o identificador original do ponto para consultar seu contexto.

## Escopo

O serviço de indexação deverá fornecer somente unidades da revisão autorizada, com o mesmo indexId e dependências de módulo comprovadas. O resolvedor valida os IDs, exclui módulos fora do escopo, rejeita versões conflitantes do mesmo arquivo e impede a entrada de testes em produção. O índice representa a revisão. A validação do commit continua sendo responsabilidade do [leitor Git](revision-sources.md).

Cada operação usa cópias das árvores fornecidas e um MemoryTypeSolver local. O chamador deve limitar o conjunto simultâneo de árvores. O resolvedor não abre o diretório de trabalho nem baixa bibliotecas. platformTypes seleciona explicitamente nomes qualificados de uma lista fechada de tipos básicos do JDK, como java.lang.Object, java.lang.Long e java.util.List. A lista vazia não registra classes de plataforma. Os metadados selecionados vêm do JDK do backend e não reproduzem versões históricas completas. Não há acesso geral ao classpath da aplicação.

## Decisões

[OverloadMatcher](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/OverloadMatcher.java) compara parâmetros em ordem, considera aridade, tipos do receptor e do argumento, e distingue conversões estritas, boxing ou unboxing e expansão de varargs. O apagamento é usado para a identidade da declaração. Em Box<String>, por exemplo, set(T) usa String ao testar o argumento e Object na chave canônica se T não tem limite explícito.

| Estado | Interpretação |
| --- | --- |
| RESOLVED | Uma declaração canônica aplicável nas regras implementadas. O motivo indica STRICT, BOXING ou VARARGS |
| POSSIBLE | Candidatos com tipo incompleto, sobrecarga ambígua ou tipo homônimo em módulos visíveis |
| UNRESOLVED | Nenhum destino comprovado no escopo. MISSING_DEPENDENCY indica uma falha de resolução de símbolo ou um tipo externo sem declaração indexada. UNRESOLVED_SYMBOL cobre os demais casos sem correspondência |

Na presença de buscar(Long), buscar(String) e buscar(String, Boolean), uma variável Long seleciona a primeira declaração. Um único argumento null preserva as duas primeiras alternativas. Parâmetros primitivos não aceitam null. A ausência de uma dependência em um ponto não interrompe a análise dos demais.

## Limites

A análise cobre declarações explícitas das unidades fornecidas. Não sintetiza métodos de bibliotecas ou construtores implícitos. Referências a métodos permanecem conservadoras e referências a construtores ainda não têm resolução de destino. A seleção não implementa integralmente a inferência genérica do compilador, expressões funcionais, todas as regras de acesso ou resolução por herança. A etapa 3.12 tratará hierarquias e polimorfismo. A 3.13 tratará injeção e frameworks. Uma declaração estática não identifica por si só a implementação executada.

## Verificação

Execute a [suíte de resolução](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaSymbolResolverTest.java) na pasta backend com JDK 21 e dependências em cache.

```bash
./gradlew test --offline --tests '*JavaSymbolResolverTest'
./gradlew build --offline
```
