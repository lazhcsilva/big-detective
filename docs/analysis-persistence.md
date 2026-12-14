# Histórico de interpretações • etapa 2.9

A migration V5 cria quatro tabelas no PostgreSQL. O Flyway aplica a migration ao iniciar o backend na configuração habitual. Os anexos cadastrados até a V4 continuam disponíveis. A atualização não dispara interpretações. A [API de análise](analysis-api.md) expõe os resultados desde a etapa 2.10.

## Operações internas

[StackTraceAnalysisService](../backend/src/main/java/br/com/bugdetective/stacktrace/application/StackTraceAnalysisService.java) usa o ID da investigação e o ID do anexo em todas as operações.

- `analyze(investigationId, traceId)` usa o UUID do anexo como chave da primeira solicitação. Repetir essa chamada obtém o ID inicial com created=false, mesmo depois de reprocessamentos.
- `analyze(investigationId, traceId, requestId)` usa um UUID escolhido para a solicitação. Reutilize a chave em tentativas da mesma operação. Para uma nova interpretação, forneça um UUID novo. Nenhuma análise anterior é sobrescrita.
- `list(investigationId, traceId, page, size)` retorna resumos do mais recente ao mais antigo, com desempate por UUID decrescente. A primeira página é zero. O tamanho deve ficar entre 1 e 100. A listagem verifica o vínculo do anexo sem ler seu conteúdo ou as linhas de detalhe.
- `get(investigationId, traceId, id)` recupera o resultado imutável gravado, sem executar o parser, reclassificar os frames ou consultar o Git.

Somente investigações abertas de projetos ativos aceitam solicitações de análise, inclusive repetições. Encerramento ou arquivamento do projeto preserva consultas. Uma investigação arquivada ou um ID fora do escopo retorna erro de recurso não encontrado.

## Dados persistidos

| Tabela | Dados e ordem de leitura |
| --- | --- |
| stack_trace_analysis | Anexo, versão do projeto, revisão, chave da solicitação, versão do interpretador, prefixos da aplicação, data, estado e contagens |
| parsed_exception | Tipo e mensagem tratada, relação, profundidade e referência ao pai no mesmo resultado. Ordem da linha do cabeçalho |
| stack_frame | Posição por exceção, linha original e marcador, módulo, classe, método, arquivo, linha Java, categoria, regra, prefixo, prioridade, motivos, estado de localização e caminho relativo |
| parsing_warning | Código e linha física. O ordinal preserva a ordem de avisos emitidos para a mesma linha |

O interpretador inicia em 1.0.0, com versão independente da aplicação. Atualize a constante PARSER_VERSION quando mudanças nas regras alterarem a interpretação. Prefixos de pacote e motivos são listas ordenadas separadas por vírgulas, caractere ausente nos identificadores aceitos e nos nomes dos enums. A origem de cada frame deriva da presença do marcador. A causa mais profunda deriva das relações gravadas.

O histórico inclui dados do anexo tratado, sujeitos às limitações do mascaramento. Não armazena o texto dos arquivos Java nem a raiz absoluta. Um caminho relativo salvo indica uma correspondência na data da análise. Para exibir código é preciso revalidar o acesso e a revisão conforme o [guia de fontes](source-resolution.md).

## Transações e concorrência

A primeira verificação usa o bloqueio de investigação e projeto já utilizado para escritas. A análise e a leitura de arquivos acontecem após liberar essa transação. Na gravação, o serviço bloqueia novamente os registros, verifica se a chave já existe e confere revisão e diretório. Duas solicitações simultâneas podem executar o cálculo, mas a chave única por anexo impede a duplicação persistida.

O adaptador usa JdbcTemplate na transação do Spring, com lotes de até 128 frames e consultas por análise, evitando buscar frames individualmente. Uma falha em qualquer etapa desfaz todas as inserções da operação.

## Testes

No diretório backend, com Docker disponível, execute `./gradlew test --tests '*AnalysisPersistenceTest'`. O teste usa PostgreSQL 17 temporário e cobre atualização da V4, concorrência, rollback, estados, histórico paginado e reconstrução do resultado.

## Atualização 0.2.0

V1 a V3 estabelecem projetos, versões, investigações e arquivamento. V4 inclui anexos. V5 liga cada análise a um anexo e a uma versão, com unicidade por anexo e chave da solicitação. As chaves compostas vinculam causas e frames ao mesmo resultado. V6 acrescenta project.application_packages, que aceita NULL para herdar os prefixos e texto vazio para desativá-los. A cópia em stack_trace_analysis.application_packages conserva os prefixos usados na análise.

A partir do parser 1.1.0, pilhas sem cabeçalho usam um grupo interno de frames. O resumo público exclui esse grupo da contagem de exceções. Na versão 0.2.0 o parser é 1.4.0. A atualização não reprocessa o histórico.
