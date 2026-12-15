# 3.7 • Métodos e construtores

[JavaMethodExtractor](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaMethodExtractor.java) recebe uma unidade Parsed da [etapa 3.5](java-source-parser.md). O extrator acompanha a travessia dos [tipos da 3.6](java-types.md) e entrega [SourceMethods](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceMethods.java) com os tipos do arquivo e seus membros explícitos em ordem de declaração. A árvore fica fora do resultado.

## O que o catálogo representa

- O símbolo contém a identidade do tipo proprietário, nome, tipos declarados dos parâmetros e intervalos inclusivos da declaração e do corpo. Métodos abstratos podem ter corpo ausente.
- Os argumentos seguem a ordem dos tipos do símbolo. Cada um registra nome, varargs e final. Parâmetros genéricos do método conservam nome e limites declarados.
- A visibilidade considera as regras implícitas de interfaces, anotações e construtores de enum. A lista de modificadores preserva somente os explícitos.
- Construtores usam `<init>` e retorno ausente. Construtores compactos de records usam os parâmetros do cabeçalho. O catálogo não sintetiza construtores implícitos, acessores ou métodos gerados.
- Membros de tipos locais e anônimos ainda não têm identidade binária comprovada e ficam fora do catálogo. Seus intervalos continuam disponíveis em localTypes.

Parâmetros primitivos, arrays primitivos e varargs primitivos permitem formar uma chave canônica. Com parâmetros de referência, a chave provisória usa a posição da declaração. A assinatura declarada preserva a grafia dos tipos sem resolver dependências. A [etapa 3.11](java-symbol-resolution.md) resolve assinaturas quando há evidência suficiente.

## Localização por linha

Use atLine com o TypeId do índice, nome do método e linha do frame. A consulta retorna os candidatos compatíveis com o menor intervalo em linhas. Em empate, todos permanecem em ordem de declaração. Sem linha válida ou com proprietário incompatível, a lista fica vazia.

Exemplos da [amostra PedidoService](../backend/src/test/resources/source-index/negocio/src/main/java/com/loja/PedidoService.java) para o nome buscar.

| Linha | Assinatura declarada |
| --- | --- |
| 18 a 20 | buscar(Long) |
| 21 | Nenhuma declaração |
| 23 | buscar(String) |

A consulta é interna. O vínculo automático de frames com declarações e a interface dependem das etapas posteriores.

## Validação

Execute em backend com JDK 21 e cache Gradle disponível.

```bash
./gradlew test --offline --tests '*JavaMethodExtractorTest' --tests '*JavaTypeExtractorTest'
```

Os [testes da 3.7](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaMethodExtractorTest.java) incluem sobrecargas, empates na mesma linha, tipos aninhados, métodos sem corpo e construtores de records e enums.
