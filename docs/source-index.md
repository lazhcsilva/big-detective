# Contrato de indexação Java e grafo • etapa 3.1

**Versão do contrato 1.** Esta especificação orienta as etapas 3.2–3.20 do [plano da Fase 3](phase-three.md). Os termos abaixo definem comportamentos esperados. A 3.1 entrega documentação, amostras e testes de integridade. Não cria tabelas, endpoints, tarefas assíncronas ou telas.

## 1. Fronteiras e entrada

A unidade de trabalho é uma versão de projeto autorizada. O cliente fornece o ID da versão e uma chave de idempotência. O servidor deriva o projeto, o diretório cadastrado, o commit e a configuração. Nunca aceitar como alvo um caminho absoluto, URL, comando ou classe carregável fornecida na requisição.

| Campo lógico | Regra |
| --- | --- |
| projectId, projectVersionId | UUIDs vinculados entre si. Projeto ativo e versão pertencente a ele. |
| revision | SHA-1 completo de commit Git validado no repositório local. Referências manuais sem commit verificável permitem apenas as consultas já previstas na Fase 2. |
| indexId, requestId | UUIDs da execução e da solicitação. Repetir a chave na mesma versão com a mesma entrada devolve o mesmo índice. Entrada divergente para a chave gera conflito. |
| indexerVersion, configHash | Versão do motor e SHA-256 de configuração canônica. Incluir regras, nível Java, conjunto de tipos externos autorizados, raízes, codificação e exclusões. Ordenar chaves e listas sem significado de ordem. |
| moduleKey, roots | Caminho relativo normalizado do módulo e raízes relativas de produção ou teste. A raiz do projeto usa o identificador lógico ponto. Separador de diretório convencional /. |
| languageLevel, encoding | Java 8, 11, 17 ou 21 por módulo. Configuração explícita tem precedência sobre declaração estática inequívoca. UTF-8 por padrão. Codificação legada depende de opção explícita e suportada. |
| applicationPackages | Copiar os prefixos efetivos conforme [regras da 2.11.5](projects.md#pacotes-da-aplicação). Prefixo classifica e não amplia autorização. |

Se o nível Java continuar desconhecido, registrar JAVA_LEVEL_UNKNOWN. Uma leitura exploratória com nível explicitamente registrado como tentativa só pode produzir resultado parcial. Nunca presumir o JDK do backend como evidência do nível do projeto.

## 2. Descoberta e leitura

1. Revalidar a raiz autorizada e o diretório real do cadastro antes de abrir o repositório. Reutilizar as proteções de [resolução de fontes](source-resolution.md). Ignorar o working tree e HEAD após escolher a revisão.
2. Ler do commit os manifestos pom.xml, build.gradle, build.gradle.kts, settings.gradle, settings.gradle.kts, build.xml e os metadados Eclipse .project e .classpath quando presentes. As exceções para metadados ocultos se limitam a esses arquivos. Não interpretar XML com DTD, entidades externas ou carregamento remoto. Tratar scripts como texto. Expressões dinâmicas geram DYNAMIC_CONFIGURATION.
3. Procurar src/main/java, src e fontes diretamente na raiz quando identificadas. Separar src/test/java e demais raízes de teste. O padrão inclui apenas produção. Evitar que src absorva fontes de teste, recursos ou raízes mais específicas.
4. Excluir .git, .env, outros caminhos ocultos, build, target, out, generated, node_modules, segredos, binários e fontes geradas fora do escopo. Aceitar somente arquivos regulares permitidos. Rejeitar travessias, links, submódulos, alternates e raízes que escapem do projeto. Nunca seguir referências externas.
5. Não executar código, wrappers, plugins, processadores de anotações ou builds do projeto. Não baixar dependências. Um tipo externo sem metadados aprovados fica sem resolução. Não usar o classpath da aplicação como se pertencesse ao projeto analisado.
6. Decodificar estritamente. Registrar hash SHA-256 dos bytes originais e a codificação. Ordenar módulos e caminhos antes de enumerar declarações. A mesma revisão e configuração devem produzir a mesma ordem, exceto IDs de execução e tempos.

## 3. Limites iniciais

Valores de projeto propostos para os primeiros testes de carga. Somente os limites de consulta da Fase 2 já existem. Reavaliar estes orçamentos com dados medidos antes da 3.20.

| Recurso | Valor inicial | Comportamento ao atingir o limite |
| --- | --- | --- |
| Árvore por execução | 100.000 entradas, caminho relativo até 4.096 caracteres | Interromper enumeração excedente e sinalizar truncamento |
| Fontes | 10.000 arquivos e 512 KiB por arquivo | Ignorar arquivo grande com aviso. Interromper a coleta ao exceder o total de arquivos |
| Lote e execução | Até 128 arquivos ou 16 MiB por lote, 256 MiB de fontes por índice | Fechar lote no primeiro limite. Liberar bytes e ASTs processados. Parar antes de exceder o orçamento global |
| Processamento | Um índice ativo por versão, inicialmente um trabalhador local, até 15 minutos | Verificar cancelamento e prazo entre arquivos e lotes. Cancelar por solicitação ou falhar por prazo sem substituir o índice anterior |
| Memória | Meta inicial de 512 MiB de heap adicional no ensaio isolado | Medir pico, registrar pressão e interromper de forma controlada antes de publicar. Bytes lidos não equivalem a memória de AST |
| Avisos | 1.000 detalhes por índice, além de totais por código | Reservar o último detalhe para WARNINGS_TRUNCATED, conservando os contadores |
| Consulta | Página padrão 20, máximo 100. Grafo com profundidade padrão 2 e máxima 5, até 200 nós e 500 arestas por resposta | Rejeitar parâmetros inválidos. Sinalizar truncamento e oferecer expansão limitada a partir de um nó |

KiB e MiB usam base 1024. O limite exato é aceito. O primeiro item acima do limite deve ter comportamento testável. Um índice interrompido por teto de descoberta só pode ser PARTIAL se houver um subconjunto coerente publicável. Falta de memória, falha transacional e perda de autorização exigem interrupção segura.

## 4. Ciclo da execução

| Estado | Saídas permitidas | Condição |
| --- | --- | --- |
| PENDING | RUNNING, CANCELLED, FAILED | Solicitação registrada e ainda sem resultado público |
| RUNNING | COMPLETED, PARTIAL, FAILED, CANCELLED | Trabalho incremental. Estados e progresso podem ser consultados |
| COMPLETED | Nenhuma | Escopo concluído, sem perda de cobertura por erro ou limite |
| PARTIAL | Nenhuma | Índice utilizável com perdas identificadas, como unidade inválida ou dependência ausente |
| FAILED | Nenhuma | Sem resultado utilizável ou impossibilidade de publicar com segurança |
| CANCELLED | Nenhuma | Cancelamento aceito antes da publicação |

Guardar solicitação, início, fim e contagens de arquivos descobertos, processados, válidos, ignorados e com erro. Durante a enumeração, mostrar contagens, sem porcentagem fictícia. Depois dela, processados = válidos + ignorados + com erro. O progresso mede trabalho, não precisão.

O trabalho pesado ocorre fora da transação de publicação. Uma nova chave solicita reindexação. Execução concorrente equivalente em andamento deve ser reutilizada ou rejeitada com conflito, sem duplicar trabalho. Em reinício, marcar execuções interrompidas como FAILED com INTERRUPTED se não for possível retomá-las com segurança.

Antes da publicação, conferir autorização, revisão, configuração e cancelamento na mesma decisão transacional. Uma mudança invalida a execução. Nunca misturar lotes de índices distintos. Somente COMPLETED ou PARTIAL podem ser publicados. Um índice parcial não substitui automaticamente um completo da mesma revisão e configuração. Preservar histórico e versão anterior. Revalidar acesso a cada leitura, inclusive de resultados antigos.

## 5. Símbolos e localização

- Cada referência inclui indexId. IDs internos não autorizam acesso entre projetos. Um arquivo é identificado no índice pelo módulo, conjunto de fontes e caminho relativo ao projeto. Um tipo acrescenta o nome binário qualificado, por exemplo com.loja.Pedido$Item.
- Uma declaração de método acrescenta o nome e os tipos dos parâmetros em ordem. Usar tipos qualificados e apagamento de genéricos quando demonstráveis. Normalizar varargs como array. Construtores usam &lt;init&gt;. O retorno, os nomes de parâmetros e modificadores não distinguem sobrecargas.
- Uma assinatura canônica pode ser `com.loja.PedidoService#buscar(java.lang.Long)`. Conservar também a forma declarada. Sem tipo resolvido, usar chave provisória pela posição da declaração no arquivo. Nunca unir símbolos apenas pelo nome simples.
- Intervalos começam em 1 e incluem ambas as extremidades. Colunas em unidades UTF-16 com tabulação de largura 1. CRLF conta como uma quebra. Registrar intervalos separados de declaração, corpo e expressão. Um ponto de chamada inclui método de origem, caminho, intervalo completo, espécie e posição do receptor quando disponível.
- Preservar argumentos por quantidade, tipos conhecidos e ordem. Guardar relações de aninhamento, condições, lançamentos e contexto diferido de lambdas e referências. Não persistir o texto integral, AST serializada, literais ou valores de anotações que possam conter dados privados.
- Em métodos sobrecarregados, usar classe, método, arquivo e linha para encontrar a menor declaração compatível. Em empate, manter candidatos. Sem linha, não abrir código por aproximação. Duplicidade de classe em módulos distintos exige vínculo de módulo verificável.

## 6. Grafo e proveniência

A direção da ligação é chamador → chamado. A ordem exibida no stack trace costuma ser a inversa. Um ponto pode ter uma declaração resolvida e diversos destinos de execução possíveis. Preservar separadamente a referência estática, os candidatos e as observações vinculadas à investigação.

| Evidência | Origem e requisito |
| --- | --- |
| RESOLVED | Declaração única justificada por assinatura e escopo. Pode ser um método de interface sem implementação determinada. |
| POSSIBLE | Candidato fundamentado por herança, qualificador ou outra evidência. Registrar todos os candidatos válidos e os motivos. |
| UNRESOLVED | Destino ausente. Preservar ponto e motivo sem criar nó de método fictício. |
| OBSERVED | Evidência do anexo ligada a analysisId, IDs e linhas dos frames do mesmo ramo e revisão. Exige associação inequívoca e adjacência verificável. Não equivale a provar a causa do bug. |

Não criar observações entre ramos, threads ou eventos, atravessando frames filtrados, avisos de lacuna ou métodos ambíguos. Uma abreviação reconstruída mantém a referência ao marcador e à origem. Não contar a reconstrução como observação independente. Um frame isolado não comprova uma aresta. Uma pilha sem cabeçalho pode sustentar adjacência explícita se a sequência estiver íntegra. Se duas chamadas na mesma linha permanecerem indistinguíveis, não escolher uma ao acaso.

A consulta inversa usa os mesmos pontos. Preservar chamadas repetidas em locais diferentes. Uma recursão mantém a aresta de retorno, mas não expande um nó já visitado no mesmo caminho. Ordenar resultados por módulo, caminho e intervalo. Não promover POSSIBLE a RESOLVED com base em frequência.

## 7. Avisos e proteção de dados

Cada aviso possui código, etapa, gravidade e, se autorizado, identificador do arquivo e intervalo. Registrar contagem, sem copiar trechos, parâmetros literais, caminhos absolutos ou mensagens brutas do parser.

| Situação | Código inicial | Tratamento |
| --- | --- | --- |
| Manifesto dinâmico ou linguagem incerta | DYNAMIC_CONFIGURATION, JAVA_LEVEL_UNKNOWN | Propor configuração manual |
| Limite, formato ou sintaxe | LIMIT_REACHED, INVALID_ENCODING, PARSE_ERROR | Registrar a perda e continuar nas demais unidades quando possível |
| Classpath incompleto | MISSING_DEPENDENCY, UNRESOLVED_SYMBOL | Guardar chamada e motivo |
| Destino não único | AMBIGUOUS_TYPE, AMBIGUOUS_CALL | Manter alternativas. Polimorfismo válido por si só não é falha |
| Reflection ou código gerado | DYNAMIC_DISPATCH, GENERATED_CODE | Explicar a limitação |
| Falha de escopo ou revisão | ACCESS_DENIED, REVISION_MISMATCH, CONFIG_CHANGED | Bloquear leitura ou publicação |
| Interrupção | TIMEOUT, INTERRUPTED, WARNINGS_TRUNCATED | Informar motivo e preservar totais disponíveis |

Os metadados também são confidenciais. Usar dados sintéticos nos testes, loopback, CSRF em escritas e autorização por projeto. Não incluir código em logs, métricas, toString ou serviços externos.

## 8. Casos de referência

As [amostras locais](../backend/src/test/resources/source-index/) não têm scripts de build. No cenário principal, web depende de negocio. O módulo legado fica separado e é incluído para testar ambiguidade quando falta o contexto de módulo. As referências javax e externo.Fila ausentes são intencionais. Os níveis são Java 8 para web, negocio e legado e Java 21 para modern.

| Arquivo e início da expressão | Expectativa do motor futuro |
| --- | --- |
| PedidoBean.java 10:16 | finalizar(Long) no módulo negocio se a dependência estiver comprovada. Sem escopo de módulo e com o homônimo em legado, AMBIGUOUS_TYPE |
| PedidoService.java 13 | throw dentro de id == null. O caminho que lança não alcança a linha 15 |
| PedidoService.java 15:16 | Declaração Pagamento.processar(String) e candidatos Pix e Cartao. Não escolher implementação sem qualificador ou evidência |
| PedidoService.java 15:36 | buscar(Long) é avaliado antes da invocação de processar. Diferenciar as duas chamadas na mesma linha |
| PedidoService.java 19:16 | Long.toString() depende da plataforma disponível para a revisão |
| PedidoService.java 27:16 | buscar(String), sem confundir com a sobrecarga Long |
| PedidoService.java 31:28 | repetir(int) aponta para si sob condição restantes > 0. A expansão termina |
| PedidoService.java 35:9 | externo.Fila.publicar() permanece UNRESOLVED por dependência ausente |
| Item.java e invalid.java.txt | Record com switch aceito no nível 21 e rejeitado no 8. Texto inválido isolado para testar erro sintático |
| observed.txt e gap.txt | Com web → negocio confirmado, a primeira pilha sustenta confirmar → finalizar. A segunda tem quatro frames ocultos e não permite inferir ligação direta |

[SourceIndexContractTest](../backend/src/test/java/br/com/bugdetective/sourceindex/SourceIndexContractTest.java) confere a estrutura das amostras com JavaParser e a leitura das duas pilhas pelo interpretador existente. Não testa resolução semântica, descoberta, autorização Git ou construção do grafo. Esses resultados são critérios de aceite das etapas posteriores.

## 9. Verificação e passagem para 3.12

Execute a partir de backend com JDK 21. A opção offline depende do cache Gradle.

```bash
./gradlew test --offline --tests '*SourceIndexContractTest'
./gradlew build --offline
```

Nas etapas seguintes, medir cobertura de arquivos válidos sobre os elegíveis e chamadas com declaração única sobre os pontos estáticos encontrados. Informar contadores separados de chamadas sem resolução e candidatos, sem contar alternativas como novas chamadas. Com denominador zero, mostrar indisponível. Medir tempo, pico de memória e avisos por projeto. Não usar cobertura como sinônimo de acurácia.

A [etapa 3.2](project-discovery.md) cobre Maven, Gradle, Ant, Eclipse, raízes de teste e exclusões com descritores em memória. A [etapa 3.3](revision-sources.md) conecta a descoberta à leitura autorizada por revisão. A [etapa 3.4](source-symbols.md) define as identidades e os intervalos das declarações. A [etapa 3.5](java-source-parser.md) gera árvores sintáticas por arquivo. A [etapa 3.6](java-types.md) extrai tipos e relações declaradas. A [etapa 3.7](java-methods.md) extrai métodos e construtores e localiza declarações por linha. A [etapa 3.8](java-attributes.md) cataloga atributos, anotações e evidências de injeção. A [etapa 3.9](java-flow.md) registra condições e exceções por intervalo. A [etapa 3.10](java-calls.md) cataloga pontos de chamada. A [etapa 3.11](java-symbol-resolution.md) resolve símbolos e sobrecargas. A 3.12 tratará herança e polimorfismo.
