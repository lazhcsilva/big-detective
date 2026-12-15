# 3.8 • Atributos, anotações e pontos de injeção

[JavaAttributeExtractor](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/JavaAttributeExtractor.java) consome um resultado Parsed e reutiliza a travessia de tipos e métodos. O resultado [SourceAttributes](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/model/SourceAttributes.java) contém o catálogo de métodos da 3.7 e os locais de declaração do arquivo. O consumidor pode consultar o resultado durante o processamento do lote.

| Consulta | Resultado |
| --- | --- |
| methods() | Métodos, construtores, tipos e arquivo da revisão |
| sites() | Tipos, campos, métodos, construtores, parâmetros e componentes de record com suas anotações de declaração |
| fields() | Uma entrada por variável, com nome, tipo declarado, modificadores, proprietário e intervalo do nome |
| injections() | Evidências de injeção explícita por campo ou parâmetro e o intervalo da anotação correspondente |

Cada parâmetro aponta para a identidade da sobrecarga e tem posição a partir de zero. Um marcador no construtor ou método gera uma evidência por parâmetro. Anotações diretas do parâmetro são examinadas separadamente. Componentes de record são registrados como componentes. Para um construtor compacto explícito, seus parâmetros usam as posições do cabeçalho.

## Interpretação das evidências

O extrator procura Autowired do Spring e Inject e EJB de javax e jakarta. QUALIFIED indica nome completo escrito no código. IMPORTED indica correspondência por import explícito. SIMPLE_NAME indica um nome simples sem resolução inequívoca, inclusive em imports com curinga. Um import explícito de custom.Inject mantém a anotação no catálogo e exclui a marca da consulta de injeções.

Por exemplo, com import javax.ejb.EJB, um campo PagamentoService pagamento anotado com @EJB aparece mesmo sem o JAR da API. Consulte site().declaredType() para o tipo, site().range() para a posição do nome e marker().range() para a anotação. O vínculo com uma implementação concreta permanece em aberto até a etapa 3.13.

As evidências são sintáticas. O extrator não verifica o comportamento do contêiner nem infere injeção implícita. Anotações como Stateless, ManagedBean, Service, Repository, Transactional e Entity são preservadas nos locais declarados. Argumentos de anotações, valores de qualificadores, inicializadores e corpos de métodos ficam fora dos metadados. Tipos locais e anônimos permanecem sujeitos aos limites da [etapa 3.6](java-types.md).

## Validação

Na pasta backend com Java 21 e dependências em cache, execute os [testes da etapa](../backend/src/test/java/br/com/bugdetective/sourceindex/infrastructure/JavaAttributeExtractorTest.java) e as regressões da travessia compartilhada.

```bash
./gradlew test --offline --tests '*JavaAttributeExtractorTest' --tests '*JavaMethodExtractorTest' --tests '*JavaTypeExtractorTest'
```
