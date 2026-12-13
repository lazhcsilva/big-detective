# Relevância e referências Java • etapa 2.8

O [FrameInspectionService](../backend/src/main/java/br/com/bugdetective/stacktrace/application/FrameInspectionService.java) é um serviço interno. Não há novo endpoint, migration ou visualização nesta etapa.

## Fluxo

1. inspect(investigationId, traceId) consulta o anexo no escopo da investigação. O contexto fornece o projeto e a revisão da versão cadastrada. Projetos arquivados preservam a análise textual sem liberar fontes.
2. O parser e o [classificador por projeto](stack-trace-interpreter.md) preservam a ordem. Configure os pacotes da aplicação para habilitar a busca. Somente APPLICATION com pacote e arquivo Java compatível com o nome da classe externa participa da leitura. Classes internas podem indicar o arquivo da classe externa.
3. A busca reúne chaves únicas de pacote e arquivo. Uma varredura atende chamadas repetidas. O resultado de inspect contém estado, caminho relativo quando disponível, prioridade e motivos, sem conteúdo do arquivo.
4. read(investigationId, traceId, headerLine, position) repete o processo para uma chamada identificada por linha do cabeçalho e posição dentro da exceção, ambas iniciadas em 1. Retorna conteúdo apenas para RESOLVED. Não recebe caminhos do cliente.

## Revisão e autorização

O adaptador [LocalSourceLookup](../backend/src/main/java/br/com/bugdetective/sourcecode/infrastructure/LocalSourceLookup.java) revalida o diretório real contra BUG_DETECTIVE_SOURCE_ROOT a cada consulta. O cadastro não distingue o modo de origem da revisão. Um SHA-1 completo, mesmo informado manualmente, precisa identificar um commit no banco local de objetos. O JGit lê a árvore desse commit sem checkout, comandos Git, execução de scripts ou rede. HEAD e alterações locais não substituem o commit selecionado.

O leitor usa metadados temporários vazios para isolar a configuração do projeto. Exige diretório .git/objects convencional, sem links ou alternates. Worktrees vinculadas e SHA-256 ficam fora do suporte Git nesta etapa. Para outros identificadores, como v1.0, a busca local percorre apenas nomes e metadados, sem seguir links ou retornar o texto. O caminho do projeto é o cadastro atual. Um rótulo e uma branch não comprovam a revisão.

Layouts atendidos incluem src/main/java, src/test/java, src e pacotes diretamente na raiz. Módulos podem preceder src. Diretórios ocultos, build, target, out, node_modules e generated são ignorados. A correspondência usa o caminho, sem analisar declarações Java ou resolver sobrecargas, trabalho previsto para a Fase 3.

| Estado | Significado |
| --- | --- |
| RESOLVED | Commit disponível, arquivo único e linha física existente |
| NOT_FOUND | Nenhum arquivo regular compatível nessa busca |
| AMBIGUOUS | Dois ou mais arquivos compatíveis, inclusive em módulos diferentes |
| INVALID_LINE | Arquivo verificado com linha ausente ou fora do intervalo |
| VERSION_MISMATCH | Revisão SHA-1 ausente ou objeto de outro tipo no repositório |
| UNVERIFIED | Candidato local único sem commit comprovado |
| UNAVAILABLE | Sem autorização, referência incompatível, origem fora da aplicação, falha ou limite de leitura |

O adaptador limita cada varredura a 100 mil entradas, o caminho relativo a 4.096 caracteres e cada arquivo UTF-8 a 512 KiB, com orçamento conjunto de 16 MiB. Arquivos binários com NUL e UTF-8 inválido ficam indisponíveis. O texto só existe em memória durante a consulta. Não registrar o conteúdo nem caminhos absolutos. Utilizar repositórios autorizados e estáveis durante a consulta. A validação de links não protege contra trocas concorrentes no sistema de arquivos.

## Prioridade

| Nível | Regra |
| --- | --- |
| HIGH | Primeiro frame explícito da exceção mais profunda da cadeia principal, da aplicação, com linha verificada |
| MEDIUM | Demais frames explícitos da aplicação com pelo menos um indicador entre primeira posição, causa mais profunda ou linha verificada |
| LOW | Demais chamadas da aplicação, inclusive reconstruídas, e origem desconhecida |
| CONTEXTUAL | JDK, frameworks, bibliotecas e classes geradas |

O avaliador registra motivos como APPLICATION, DEEPEST_RECORDED, FIRST_FRAME, VERIFIED_LINE e RECONSTRUCTED. A prioridade sugere por onde iniciar a inspeção. Não confirma causa raiz nem comprova que o binário em execução foi construído a partir da revisão selecionada.

## Validação local

Em backend, execute `./gradlew test --tests '*LocalSourceLookupTest' --tests '*FrameInspectionServiceTest'`. Os testes criam repositórios Git em diretórios temporários. Para inspecionar o resultado no IntelliJ, depure prioritizesVerifiedLineInDeepestCauseAndRechecksAccess e expanda result após a chamada a inspect.
