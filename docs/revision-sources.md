# 3.3 • Leitura segura por revisão

[GitRevisionSources](../backend/src/main/java/br/com/bugdetective/sourceindex/infrastructure/GitRevisionSources.java) implementa [RevisionSources](../backend/src/main/java/br/com/bugdetective/sourceindex/application/RevisionSources.java). A entrada é interna. O futuro serviço de indexação deve obter o diretório canônico e o SHA-1 completo da versão cadastrada após conferir projeto, versão e autorização. O leitor por si só não verifica esse vínculo no banco.

## Fluxo

1. Validar o diretório com SourceDirectory na abertura, antes de entregar cada lote e ao concluir. GitObjectStore, compartilhado com a consulta da Fase 2, verifica o banco local de objetos, recusa links e alternates e usa metadados temporários isolados.
2. Abrir o commit pelo identificador recebido. HEAD, nomes de branch, tags anotadas e referências abreviadas não são aceitos como substitutos. Conferir o ID Git dos objetos lidos. Falhas no commit ou na árvore interrompem a operação.
3. Enumerar arquivos regulares e executáveis da árvore. Ignorar links e submódulos. Entregar caminhos e descritores à [descoberta da 3.2](project-discovery.md). Por padrão o chamador deve usar includeTests=false. Para incluir testes, usar true.
4. Decodificar os descritores e fontes com a codificação da solicitação. O padrão é UTF-8 estrito. LATIN1 e WINDOWS_1252 exigem seleção explícita para a revisão inteira. Conteúdo com NUL ou codificação inválida gera INVALID_ENCODING. Objetos de arquivo inacessíveis ou com integridade inválida geram UNAVAILABLE. Nunca completar a leitura com o diretório de trabalho.
5. Consumir os lotes em ordem de caminho. Cada unidade contém módulo, nível Java para o [parser](java-source-parser.md), raiz, escopo, caminho, codificação, texto e SHA-256 dos bytes originais. O consumidor deve liberar o lote após processá-lo e descartar resultados provisórios se a execução lançar exceção.

## Orçamentos

| Recurso | Comportamento |
| --- | --- |
| Banco de objetos | Até 100 mil entradas físicas na verificação inicial. Excesso impede abertura |
| Árvore do commit | Até 100 mil entradas, 4.096 caracteres por caminho e 16 Mi de caracteres acumulados nos caminhos. Até 16 MiB por objeto de árvore ou commit e 256 MiB de árvores |
| Conteúdo | Até 10 mil candidatos Java, 512 KiB por arquivo e 256 MiB de leitura incluindo descritores e bytes inválidos |
| Lote | Até 128 fontes ou 16 MiB de bytes originais, o que ocorrer primeiro |
| Avisos de leitura | Até 999 detalhes e um marcador WARNINGS_TRUNCATED. counts preserva totais por código. Os avisos de descoberta ficam em discovery |
| Prazo | 15 minutos na varredura com verificação cooperativa de prazo e interrupção entre entradas, descritores, fontes e lotes |

O relatório contabiliza arquivos e bytes efetivamente entregues. LIMIT_REACHED indica cobertura incompleta. Os limites de bytes não medem o heap da JVM. O ensaio de carga e a política de publicação do índice permanecem previstos no [plano da Fase 3](phase-three.md). O leitor pressupõe um banco Git local estável durante a execução. As verificações de links não oferecem isolamento contra alterações simultâneas maliciosas no sistema de arquivos.

## Regressão

Na pasta backend com Java 21 e dependências em cache, execute os testes com repositórios temporários.

```bash
./gradlew test --offline --tests '*GitRevisionSourcesTest' --tests '*LocalSourceLookupTest'
```
