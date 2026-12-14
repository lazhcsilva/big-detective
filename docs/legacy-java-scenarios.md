# Cenários de investigação em Java legado • 2.11.6

A matriz usa entradas sintéticas, o backend Java 21 e o prefixo de aplicação `com.loja`. As referências a Java 8, IDEs e servidores descrevem o formato das amostras. A execução não exige instalar essas versões, iniciar um WildFly ou consultar um ambiente corporativo.

## Matriz de aceite

| Amostra | Verificação | Resultado esperado |
| --- | --- | --- |
| [Java 8, WildFly e JSF](../backend/src/test/resources/legacy-java/java8-jsf.txt) | JSF, PrimeFaces, Undertow, reflexão e método nativo | Duas exceções, nove frames. Ocultar frameworks mantém três. Só aplicação mantém PedidoBean, ID 5, linha física 7. |
| [EJB e Hibernate](../backend/src/test/resources/legacy-java/ejb-hibernate.txt) | Transação, JPA, Hibernate, JDBC, proxy Weld e abreviações | Quatro exceções, onze frames, sete da aplicação, um proxy. A causa mais profunda é SQLIntegrityConstraintViolationException na linha 12. |
| Mesma amostra, causa SQL | Seleção e reconstrução a partir de `... 2 more` | Três frames, dois da aplicação. As chamadas originais estão nas linhas 10 e 3. A abreviação fica na linha 14. |
| Mesma amostra, EAR com WAR e JAR | Caminhos de web, negocio e dados, inclusive uma chamada reconstruída | Cada consulta abre o arquivo da revisão selecionada. O deployment é metadado e não escolhe entre classes duplicadas. |
| [Eclipse](../backend/src/test/resources/legacy-java/eclipse.txt) | Debug sem cabeçalho, linha indisponível e classe sem pacote | A análise parcial preserva as chamadas. Os dois frames intermediários têm estado UNAVAILABLE. |
| [IntelliJ](../backend/src/test/resources/legacy-java/intellij.txt) | Copy Stack com doze frames ocultos, arquivo sem linha e linha fora do intervalo | A análise parcial preserva quatro frames. Os dois intermediários têm estado INVALID_LINE quando o arquivo existe na revisão. |
| Eclipse longo, gerado no teste | Mil interceptadores, uma chamada de negócio e outra thread | A última página contém o frame 1001, linha 1002. O filtro preserva o ID. MULTIPLE_THREADS interrompe a leitura na linha 1003. |

A exceção de integridade indica a natureza da falha. A amostra não permite concluir qual restrição foi violada.

## Revisões e arquivos

[FrameInspectionServiceTest](../backend/src/test/java/br/com/bugdetective/stacktrace/FrameInspectionServiceTest.java) cria repositórios Git temporários. Cada caso da matriz de revisões começa com uma classe sob src ou src/main/java. A segunda revisão adiciona a mesma classe em outro módulo. O teste altera ainda o arquivo local e confirma que a primeira revisão fornece o conteúdo original e que a segunda retorna AMBIGUOUS e bloqueia a leitura. Os casos de linhas indisponíveis usam outro repositório com dois arquivos e conferem também NOT_FOUND e RESOLVED.

[StackTraceAnalysisApiTest](../backend/src/test/java/br/com/bugdetective/StackTraceAnalysisApiTest.java) verifica os resultados persistidos e os filtros HTTP com PostgreSQL descartável. [O teste no Chrome](../scripts/analysis-ui.mjs) usa a mesma amostra EJB para verificar a árvore, os filtros e a navegação até o marcador original.

## Teste manual

1. Em um projeto de teste autorizado, configure o pacote `com.loja`. Mantenha as configurações dos projetos reais intactas.
2. Em uma investigação aberta, anexe o conteúdo de ejb-hibernate.txt e selecione **Interpretar stack trace**.
3. Confira os onze frames e clique em **Só aplicação**. Devem permanecer sete.
4. Selecione a exceção SQL. A troca de exceção redefine os filtros. Confira três frames e reaplique **Só aplicação** para obter dois.
5. Expanda PedidoDAO e clique em **Abreviação · linha 14**. O original deve destacar `... 2 more`.

As amostras contêm apenas texto. O botão **Ver código** depende dos fontes e da revisão Git do projeto cadastrado. A ausência das classes fictícias em outro repositório é esperada.

## Reprodução automatizada

A partir da raiz do projeto, com Java 21, Node 22, Docker e Chrome disponíveis, execute os comandos abaixo. O modo offline do Gradle exige as dependências em cache.

```bash
(cd backend && ./gradlew build --offline --console=plain)
(cd frontend && npm test && npm run build)
python3 scripts/validate-phase-one.py --analysis
```
