# Interpretador Java • especificação 2.1

Domínio implementado na 2.2 e leitura de cabeçalhos na 2.3 e extração de frames na 2.4. A etapa 2.5 integra esses componentes na cadeia principal e a 2.6 interpreta supressões e abreviações. Consulte o [contrato do anexo](stack-traces.md) e os [15 exemplos sintéticos](../backend/src/test/resources/stacktrace/).

## Fronteiras

1. A aplicação obtém o anexo por `StackTraceService.get(investigationId, id)`, que verifica a investigação e busca o par de IDs. A futura ação de análise exige também permissão de escrita, conforme os estados da Fase 1. O GET existente continua sem efeitos colaterais.
2. O futuro `JavaStackTraceParser.parse(content)` recebe somente o texto persistido por `StackTrace.capture`. Não altera o anexo, não tenta reverter máscaras e não usa Spring, relógio, rede, arquivos ou banco. Nunca registrar conteúdo, mensagens ou trechos em logs, erros ou toString.
3. A aplicação associa o resultado ao anexo, revisão, regras e versão do parser. Classificação (2.7), leitura autorizada (2.8), persistência (2.9), HTTP (2.10) e interface (2.11) ficam fora do parser. Não inferir a causa raiz do bug nem interpretar SQL State como campo próprio.

## Saída e invariantes

- StackTraceAnalysis contém estado, exceções em ordem de leitura e avisos ordenados por linha e ocorrência. Mesma entrada e versão produzem o mesmo resultado. Nenhum UUID aleatório no parser.
- ParsedException contém linha do cabeçalho como identificador local, linha do pai ou null, relação ROOT, CAUSE ou SUPPRESSED, profundidade (raiz zero), nome qualificado, nome simples, mensagem opcional e frames ordenados. A causa mais profunda segue apenas CAUSE a partir da raiz. Não atravessa SUPPRESSED.
- StackFrame contém posição por exceção (a partir de 1), linha física do anexo, módulo opcional, classe qualificada, método, arquivo e linha Java opcionais, tipo SOURCE, NATIVE ou UNKNOWN e origem EXPLICIT ou RECONSTRUCTED. Para reconstruções guardar também a linha do marcador e o vínculo com o frame original. Contar frames explícitos e reconstruídos separadamente.
- ParsingWarning contém código e linha física, sem reproduzir texto. COMPLETE indica estrutura reconhecida sem avisos, mesmo com Unknown Source ou sem mensagem. PARTIAL requer ao menos uma exceção ou frame válido e um aviso. UNRECOGNIZED indica ausência de cabeçalho e de frames válidos, sem frames inventados, com NO_EXCEPTION na linha 1 em vez de avisos por linha. Uma falha interna é erro de execução.
- Posições físicas começam em 1, inclusive linhas vazias. Aceitar LF, CRLF e CR sem contar CRLF duas vezes. Campos ausentes usam null. Preservar a ordem, sem eliminar chamadas repetidas.

## Domínio implementado na 2.2

Os [records de domínio](../backend/src/main/java/br/com/bugdetective/stacktrace/domain/model/) recebem dados já estruturados. As listas são cópias imutáveis. O anexo StackTrace continua independente. Os [testes unitários](../backend/src/test/java/br/com/bugdetective/stacktrace/domain/model/StackTraceAnalysisTest.java) constroem os objetos diretamente.

- StackTraceAnalysis.status() deriva o estado. deepestCause() retorna a última exceção da cadeia principal, a própria raiz quando isolada ou Optional.empty() sem raiz. countFrames(origin) separa as duas origens.
- ParsedException.simpleName() deriva o nome simples. parentLine identifica o cabeçalho pai. A lista segue a ordem física, com supressões antes da causa do mesmo pai.
- StackFrame.traceLine identifica a linha explícita original. Em reconstruct(position, marker), markerLine aponta para a abreviação atual. A análise valida o sufixo contra o pai imediato. SourceReference representa arquivo e linha Java informados, sem garantir que o arquivo existe.
- FrameCategory e FrameRelevance reservam o vocabulário das etapas 2.7 e 2.8. Um frame recém-interpretado ainda não recebe classificação ou prioridade.

## Cabeçalhos implementados na 2.3

[JavaExceptionParser](../backend/src/main/java/br/com/bugdetective/stacktrace/domain/parser/JavaExceptionParser.java) recebe uma lista de linhas do texto tratado e um índice válido iniciado em zero. O chamador pode usar `content.lines().toList()` para separar LF, CRLF e CR. O parser não acessa arquivos ou serviços.

`parseAt(lines, index)` retorna um Optional de Header. O cabeçalho informa a linha física a partir de 1, quantidade de linhas consumidas, relação indicada pelo prefixo, tipo qualificado, nome simples e mensagem. Sem separador nem continuação, a mensagem é null. Com dois-pontos sem conteúdo, é vazia. O chamador avança por `lineCount()` quando há correspondência. Caso contrário, deve verificar a linha com as demais regras.

Uma linha em branco, máscara, frame, marcador, novo cabeçalho ou log reconhecido encerra a mensagem sem consumir a linha. Logs são reconhecidos por níveis convencionais em maiúsculas ou horários e datas em formatos usuais. Outros textos podem ser ambíguos. Um identificador qualificado como `exemplo.Falha` é um candidato sintático, sem verificar a hierarquia Java.

O leitor não processa linhas acima de 16.384 unidades UTF-16. O coordenador verifica esse limite antes de despachar cada linha e emitir LIMIT_REACHED. O coordenador atribui pai e profundidade e emite os avisos.

## Frames explícitos implementados na 2.4

[JavaStackFrameParser](../backend/src/main/java/br/com/bugdetective/stacktrace/domain/parser/JavaStackFrameParser.java) lê uma linha por vez. Em `parse(line, traceLine, position)`, o chamador informa a linha física do anexo e a posição dentro da exceção, ambas iniciadas em 1. O resultado é um Optional de StackFrame com origem EXPLICIT.

Por exemplo, para `at br.com.loja.Pedido.salvar(Pedido.java:87)` na linha física 12, terceira chamada da exceção, o frame tem traceLine 12, position 3 e source.lineNumber 87. className() preserva br.com.loja.Pedido, simpleClassName() retorna Pedido e packageName() retorna br.com.loja ou null quando não há pacote.

O prefixo opcional de módulo mantém a versão quando presente, como java.base@21.0.1. Os nomes de classes internas, lambdas e proxies ficam intactos. Um arquivo sem número mantém lineNumber null. Native Method e Unknown Source têm localizações distintas e source null. A leitura aceita nomes de arquivos sem espaços ou separadores de caminho. Não consulta o sistema de arquivos.

O coordenador deve verificar o limite de linha antes da classificação. Dentro do limite, `isFrameLine(line)` identifica o prefixo at. Se o prefixo existe e parse retorna vazio, o coordenador poderá emitir MALFORMED_FRAME. As demais linhas seguem para as outras regras. O coordenador associa os frames explícitos às exceções. A reconstrução de abreviações usa o contexto da exceção pai.

## Cadeia principal implementada na 2.5

[JavaStackTraceParser.parse(content)](../backend/src/main/java/br/com/bugdetective/stacktrace/domain/parser/JavaStackTraceParser.java) recebe o conteúdo já tratado pelo domínio. A chamada é local, sem persistência ou acesso a arquivos. Cada execução mantém seu próprio estado. O resultado é um StackTraceAnalysis imutável.

O primeiro cabeçalho principal estabelece a indentação base. Cada Caused by válido nesse nível fecha a exceção anterior, preserva seus frames e abre a próxima com a linha do pai e a profundidade incrementada. As posições recomeçam em 1, inclusive quando o pai não tem frames. Uma segunda raiz encerra a leitura com aviso. Um marcador truncado isola o ramo afetado. Sem raiz nem frames válidos, o resultado é UNRECOGNIZED.

No exemplo multiple-causes.txt, as linhas 1, 3 e 4 formam a cadeia. A linha 5 integra a mensagem da PSQLException e a linha 6 é seu primeiro frame. deepestCause() indica a última exceção registrada da cadeia principal. A origem do problema ainda precisa de investigação.

## Supressões e abreviações implementadas na 2.6

A pilha de contextos guarda os ramos ativos por indentação. Em suppressed-exception.txt, o cabeçalho da linha 3 é uma supressão da raiz. A causa da linha 5 pertence à supressão. A linha 7 volta à indentação inicial e é a causa principal mais profunda. Uma referência circular produz CIRCULAR_REFERENCE sem criar uma exceção ou seguir a referência. Um cabeçalho inválido isola os descendentes ambíguos até uma relação compatível.

Em omitted-frames.txt, o marcador da linha 7 pede os dois últimos frames do pai. Os frames da filha têm traceLine 6, 3 e 4, com posições 1, 2 e 3. Os dois últimos têm markerLine 7 e origem RECONSTRUCTED. Uma nova abreviação em um descendente preserva traceLine e registra seu próprio marcador.

Contagens inválidas, pai com lacunas e marcadores repetidos ou fora da posição terminal geram INVALID_OMISSION. O interpretador conserva os frames explícitos e descarta expansões inconsistentes. Quando a expansão excederia o limite global, nenhum dos frames solicitados é adicionado. O texto tratado do anexo continua disponível para consultar o marcador pelo número da linha.

Os [testes da etapa 2.6](../backend/src/test/java/br/com/bugdetective/stacktrace/domain/parser/AdvancedStackTraceParserTest.java) comparam o manifesto completo em LF, CRLF e CR. A interpretação continua local, sem alterações na API ou na interface.

## Classificação de frames • etapa 2.7

A classificação ocorre após a interpretação. O [classificador](../backend/src/main/java/br/com/bugdetective/stacktrace/domain/classification/StackFrameClassifier.java) preserva a ordem de leitura, os frames repetidos, a linha do cabeçalho e o vínculo com o frame original. Cada ClassifiedFrame informa category, rule e matchedPrefix. O prefixo é nulo para nomes gerados e origens desconhecidas. As regras são heurísticas e não comprovam acesso ou correspondência com o código-fonte.

### Pacotes de cada projeto

Em **Projetos → Editar**, salve um prefixo Java por linha. A lista do projeto substitui a configuração do servidor, inclusive quando vazia. Consulte [a precedência e os limites](projects.md#pacotes-da-aplicação). Para configurar um padrão opcional pelo IntelliJ, adicione aos argumentos de programa as propriedades abaixo, substituindo o UUID fictício pelo ID do projeto. Mantenha os argumentos existentes. A chave usa o ID do projeto, não o da versão ou da investigação.

```text
--bugdetective.classification.projects.12345678-1234-1234-1234-123456789abc[0]=com.loja
--bugdetective.classification.projects.12345678-1234-1234-1234-123456789abc[1]=br.erp
```

Somente mudanças nos argumentos de inicialização exigem reiniciar o backend. Prefixos vazios, com segmentos ausentes, caminhos ou curingas impedem a inicialização. Sem configuração, apenas as regras internas se aplicam. Não registre nomes de pacotes privados no repositório.

### Ordem das regras

1. GENERATED tem precedência para padrões de nomes CGLIB, $Proxy seguido de dígitos e classes com sufixo $$Lambda$ numérico. Um método lambda$salvar$0 por si só preserva a categoria da classe.
2. JDK usa os prefixos reservados no classificador, incluindo java, jdk e pacotes selecionados de javax. Não se presume que todo javax pertença ao JDK.
3. O prefixo mais específico decide entre APPLICATION, FRAMEWORK e LIBRARY. Em empate, prevalece a regra interna. Por exemplo, org não sobrepõe org.springframework. Pacotes são sensíveis a maiúsculas e exigem limites de segmento. com.loja inclui com.loja.erp e exclui com.lojas.
4. UNKNOWN com NO_MATCH preserva os demais casos. A lista de frameworks e bibliotecas é deliberadamente limitada.

### Uso no backend

```java
var classifier = projectFrameClassifiers.forProject(projectId);
var all = classifier.classify(analysis);
var application = classifier.filter(analysis, FrameCategory.APPLICATION);
```

As listas são imutáveis. A análise original permanece independente das regras do projeto. O [teste do classificador](../backend/src/test/java/br/com/bugdetective/stacktrace/StackFrameClassifierTest.java) demonstra a integração com o parser e a configuração local por UUID.

## Processamento sequencial

Percorrer uma vez as linhas, preservando a indentação antes de identificar o conteúdo. Uma tabulação vale quatro espaços para comparar níveis. Usar padrões ancorados por linha e pilha iterativa de contextos. Antes de reconhecer texto livre, testar nesta ordem:

1. Ignorar linhas vazias para a estrutura. Uma linha isolada *** gera MASKED_LINE e nunca integra uma mensagem. Não expor o texto pré-mascaramento.
2. Detectar [CIRCULAR REFERENCE: ...] também após marcadores. Emitir CIRCULAR_REFERENCE sem seguir o vínculo.
3. Reconhecer Suppressed: e Caused by: antes de um cabeçalho Java. A primeira exceção principal admite o prefixo Exception in thread "nome" e um tipo qualificado por pontos ou um tipo simples terminado em Exception, Error ou Throwable. Aceitar identificadores Java e $. Separar a mensagem no primeiro dois-pontos após o tipo e remover um espaço separador. Sem separador, mensagem null. Preservar os outros dois-pontos. Anexar continuações textuais antes do primeiro frame com LF, exceto marcadores, logs reconhecíveis e novos cabeçalhos. Fora desse contexto, gerar UNRECOGNIZED_LINE. Uma segunda raiz gera MULTIPLE_ROOTS e encerra a leitura antes dela.
4. A raiz define a indentação base. Suppressed abre um filho do contexto ativo mais próximo com indentação menor. Caused by abre um filho do último contexto de mesma indentação, após fechar contextos mais internos. Isso permite causas sucessivas e o retorno de uma supressão à cadeia principal. Uma relação sem pai compatível gera INVALID_RELATION. Não mudar o contexto por suposição.
5. Reconhecer at seguido de [módulo/]classe.método(local). Separar no último ponto antes dos parênteses. Preservar $, lambdas, proxies, <init> e <clinit>. Local pode ser arquivo, arquivo:linha positiva até Integer.MAX_VALUE, Native Method ou Unknown Source. Nos dois últimos casos arquivo e linha são null. Um frame truncado ou inválido gera MALFORMED_FRAME. Um frame sem contexto não cria uma raiz.
6. Para ... N more, consultar os últimos N frames já resolvidos do pai imediato, na mesma ordem. Aceitar uma única abreviação terminal por exceção filha. Validar dígitos e limites antes da conversão e alocação. Se N não for positivo, exceder o total ou o sufixo estiver incerto, manter o marcador pendente com INVALID_OMISSION, sem expansão parcial. Uma lacuna mascarada ou frame inválido na lista do pai impede reconstrução segura. Referenciar os frames existentes sem copiar textos.
7. Demais linhas geram UNRECOGNIZED_LINE. Conservar o que foi identificado. Não descartar o anexo em caso de resultado parcial.

## Limites iniciais para validação em 2.12

O upload já limita a entrada a 256 KiB UTF-8. A interpretação aceita até 16.384 caracteres UTF-16 por linha, 256 exceções, 64 níveis incluindo a raiz, 8.192 frames somando reconstruções e 100 avisos incluindo o terminal. Se exceder um limite, parar antes do item excedente e emitir LIMIT_REACHED na linha correspondente (reservar a última vaga de aviso). Sem raiz, manter UNRECOGNIZED com LIMIT_REACHED nesse caso. Não truncar campos silenciosamente. Medir custo antes de ajustar esses valores.

Os testes exercitam os limites e entradas acima deles. O controle de tamanho do upload permanece na camada de captura.

## Oráculo dos exemplos

[expected.json](../backend/src/test/resources/stacktrace/expected.json) relaciona cada arquivo ao estado, às linhas de cabeçalhos e de frames explícitos e aos avisos esperados. Cada relação usa a linha do filho, a do pai e o tipo. A primeira exceção é a raiz. A expansão indica linhas originais em ordem. São projeções para testes, não o contrato HTTP.

- simple-exception preserva “Pedido: inválido” e distingue a linha física 2 da linha Java 87.
- nested-exception ignora o prefixo da thread para extrair exemplo.Falha. A segunda mensagem é null.
- multiple-causes mantém “Autenticação recusada” e a linha seguinte na mesma mensagem. A causa mais profunda registrada é PSQLException.
- suppressed-exception termina a cadeia principal na linha 7. A causa na linha 5 pertence à supressão da linha 3.
- omitted-frames produz a sequência 6, 3, 4 na segunda exceção. invalid-count não expande nada.
- native-method extrai java.base e NATIVE. unknown-source preserva Outer$1 e UNKNOWN. spring-proxy mantém Pedido.java sem linha. lambda-expression preserva os três nomes de método.
- Nos demais casos, comparar exatamente os avisos, linhas e estados do manifesto. Repetir os casos com LF e CRLF. A partir de 2.3, implementar testes parametrizados por comportamento e evitar usar o parser para gerar as expectativas.

## Referências ao código-fonte

Consulte o [guia de relevância e leitura de fontes da etapa 2.8](source-resolution.md).

## Pilhas de IDE • parser 1.1.0

O primeiro frame Java válido sem raiz abre um grupo de chamadas ancorado na própria linha física. O grupo interno usa o nome reservado `<frames>`, impossível como tipo Java. Isso preserva as chaves de classificação e persistência. O grupo não integra `exceptions()` e não recebe causa ou mensagem. A análise é parcial com aviso MISSING_HEADER. Um cabeçalho posterior encerra o grupo para evitar misturar pilhas.

O marcador de IDE `N hidden frames` ou `1 hidden frame` gera HIDDEN_FRAMES com contagem positiva de até 2147483647. O adaptador persiste o contador no código textual `HIDDEN_FRAMES:N`. Marcadores não criam chamadas nem permitem reconstruir sufixos de uma pilha incompleta. A origem `<generated>:-1` é UNKNOWN, sem arquivo nem número de linha.

## Eclipse JDT • parser 1.2.0

O formato em inglês da visão Debug usa `Tipo.metodo(argumentos) line: N`. A assinatura permanece no original. O parser aceita números positivos até 2147483647, `not available` e `not available [native method]`. Em `Filha(Base).executar() line: 7`, Base identifica o tipo que declara o método. A referência de arquivo segue a convenção Tipo.java, usando a classe externa para nomes binários com $. Trata-se de uma inferência, sujeita à verificação de pacote, caminho e revisão Git. Um nome simples não autoriza busca por aproximação.

O rótulo `Thread [main] (Suspended)` não identifica uma exceção. Após o primeiro grupo, outra thread encerra a leitura com MULTIPLE_THREADS. O anexo original permanece inteiro. Os formatos em outros idiomas, rótulos personalizados e deployments do WildFly não fazem parte desta etapa.

## WildFly e JBoss • parser 1.3.0

ServerLog reconhece o formato textual com data e hora opcionais, nível, [logger] e (thread). Ele preserva os números das linhas físicas e normaliza apenas a cópia de leitura. Em mensagens como WFLYEJB0034, o parser procura um tipo Java terminado em Exception, Error ou Throwable após o separador de mensagem. Os códigos de servidor e o contexto ficam disponíveis no original tratado.

Depois do início de uma pilha, uma linha prefixada só continua o evento se pertencer ao mesmo logger e thread e começar com at, Caused by, Suppressed ou reticências. Outro evento interrompe a leitura e gera NEXT_LOG_EVENT na linha correspondente. O resultado é parcial. Essa regra conservadora pode separar mensagens multilinha. Sem prefixo, não há garantia de isolamento entre requisições intercaladas. Prefira um incidente por anexo.

O campo moduleName conserva o identificador sem as barras finais, inclusive a versão em org.jboss.as.ejb3@26.1.3.Final, o slot em org.jboss.logging:main e o subdeployment em deployment.loja.ear.web.war. Em deployment.app.war/jdk.proxy11, mantém ambos os componentes. O prefixo é metadado e não participa da busca de arquivos. A classificação específica Java EE e Jakarta EE fica para 2.11.4.

## Java EE e Jakarta EE • versão 1.4.0

A classificação usa a classe do frame. O nome do módulo e os sufixos Bean, DAO ou Service não determinam a categoria. A versão 1.4.0 mantém o formato das análises anteriores e identifica a revisão das regras para novos processamentos.

- FRAMEWORK inclui as APIs faces, el, ejb, persistence, enterprise, inject, interceptor, transaction, validation, ws.rs e servlet nos dois espaços de nomes, javax e jakarta. Inclui também Mojarra, MyFaces, PrimeFaces, Weld, Hibernate, Undertow, RESTEasy, WildFly e pacotes selecionados do JBoss.
- JDK mantém javax.sql, javax.naming e javax.transaction.xa. O pacote com.sun.faces é mais específico que com.sun e identifica Mojarra. Prefixos parecidos como javax.facesx não são correspondências.
- GENERATED inclui as regras WELD_PROXY, EJB_VIEW e HIBERNATE_PROXY para padrões reconhecidos de nomes gerados. Elas têm precedência sobre o pacote da aplicação. As regras são heurísticas. Classes de negócio com nomes como PedidoProxy continuam seguindo as regras de pacote.
- Os frames de infraestrutura mantêm relevância CONTEXTUAL. O filtro de frameworks mantém os proxies disponíveis. Só aplicação restringe a categoria a APPLICATION.

O histórico conserva a categoria e a regra originais. Para aplicar a classificação atual em um anexo anterior, reprocessar e comparar as análises pelo histórico.
