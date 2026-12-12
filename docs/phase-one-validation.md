# Encerramento da Fase 1 • 12/12/2026

Base funcional validada em 5b62c0e, merge do PR #10. A etapa 1.12 acrescenta a validação e atualiza a documentação. O escopo de aceite é a execução local por um desenvolvedor. A análise automática começa na Fase 2.

## Evidências de execução

| Verificação | Resultado observado |
| --- | --- |
| Cópia limpa de git archive HEAD | Sem .env, builds anteriores ou node_modules do projeto |
| Gradle Wrapper com JDK 21 | BUILD SUCCESSFUL, 36 testes, zero falhas, erros ou ignorados |
| Flyway em PostgreSQL 17 descartável | Quatro migrações aplicadas até V4. Teste adicional de V1 para V2 com registro existente |
| npm ci, npm test e npm run build | 21 testes aprovados, compilação TypeScript e build Vite concluídos |
| OpenAPI e CSRF | 21 operações em /api/v1, POST sem token recusado com 403 |
| Chrome 159, 1366 × 900 | Cadastro de projeto e revisão manual, investigação, anexo, mascaramento e conclusão |
| Chrome 159, 390 × 900 | Segunda investigação sem anexo, início, conclusão e consulta pelo dashboard |
| Dashboard | Base vazia inicial, um projeto ativo e duas investigações concluídas ao final |

Os 57 testes automatizados não incluem o roteiro de navegador. A verificação de largura mede transbordamento horizontal em telas selecionadas. Não substitui uma auditoria visual ou de acessibilidade. As dependências locais e imagens Docker podem vir de cache. Não foi realizado um teste em sistema operacional recém-instalado.

## Como reproduzir

Na raiz, use JDK 21, Node 22.12 ou posterior compatível, npm, Python 3, Google Chrome e Docker local. Em uma cópia recém-extraída sem .tools, forneça Node pelo PATH ou siga o README. As etapas de build recriam artefatos e npm ci reinstala as dependências. Prefira uma cópia de trabalho separada.

```bash
export PATH="$PWD/.tools/node_modules/.bin:$PATH"
(cd backend && ./gradlew build)
(cd frontend && npm ci && npm test && npm run build)
python3 scripts/validate-phase-one.py
```

O script exige um único JAR executável já construído. Ele instala playwright-core 1.56.1 apenas em pasta temporária, cria um diretório fictício autorizado e inicia um PostgreSQL descartável em loopback. O Spring Boot recebe credenciais temporárias e uma porta dinâmica. O preview Vite encaminha API e Actuator exclusivamente à instância de teste. O Chrome opera sem interface gráfica com sandbox habilitado. O encerramento normal libera serviços e pasta temporária. Não execute phase-one.mjs separadamente.

## Contratos e critérios de aceite

| Entrega | Evidência e escopo |
| --- | --- |
| 1.1 a 1.3 | Build, V1/V2, mapeamento e testes de ProblemDetail, erros de entrada, conflitos e falhas internas |
| 1.4 e 1.5 | Projetos (5 operações) e versões (4). Busca, diretórios, unicidade por projeto e referências Git nos testes de integração |
| 1.6 e 1.7 | Investigações (7, incluindo contexto) e stack traces (3). Histórico, restrições de transição, limites em UTF-8 e visibilidade dos anexos |
| 1.8 e 1.9 | Navegação, sessão CSRF (1), dashboard (1), estado vazio, agregações e atalhos |
| 1.10 e 1.11 | Formulários com API real, navegação pelo título e texto mascarado na consulta individual |
| 1.12 | Roteiro repetível, documentação, revisão de riscos e plano da fase seguinte |

A contagem exclui Actuator e as rotas de documentação. O roteiro consulta o catálogo OpenAPI. A suíte cobre comportamento com cenários selecionados, sem garantir todas as combinações possíveis. Não houve migração sobre o volume de desenvolvimento nesta etapa.

## Revisão e limites

- Segurança local. SecurityConfiguration.java, linhas 13–32, libera rotas específicas sem autenticação. CSRF protege a sessão do navegador nas escritas. Não expor a API ou o proxy na rede. Processos locais ainda podem consultar o conteúdo. Autenticação e autorização devem preceder uso compartilhado.
- Dados. StackTrace.java, linhas 12–28, mascara padrões conhecidos. O filtro não garante anonimização. Revise dados antes do envio. O arquivamento não apaga registros e não há expiração automática. Definir retenção antes de usar logs corporativos.
- Integridade. LocalSourceDirectory.java, linhas 23–33, valida a raiz na operação. Revalidar cada arquivo durante a futura indexação. HEAD não preserva mudanças sem commit. Não presumir correspondência entre a versão cadastrada e o código em execução.
- Erros. GlobalExceptionHandler.java, linhas 29–54, publica mensagens próprias e reduz falhas inesperadas a um texto genérico. Manter mensagens de negócio sem dados pessoais. Os filtros de segurança não seguem necessariamente o contrato MVC.
- Manutenção. O domínio permanece separado do JPA. O dashboard usa uma consulta de leitura específica. Forms.tsx e Projects.tsx exportam componentes reutilizados por investigações. Uma futura extração para componentes comuns pode reduzir o acoplamento. As invalidações do dashboard em ambos os módulos e a paginação repetida são candidatas a consolidação quando o contrato evoluir.
- Escopo. Nenhum defeito bloqueante foi reproduzido nos fluxos testados. Não foram avaliados carga, todas as resoluções de tela, navegadores adicionais ou restauração de backup.

## Próximo marco

Fase 2. Começar por um parser determinístico de stack traces Java com exemplos sintéticos. Cobrir exceção simples, causas encadeadas, frames omitidos, entradas incompletas e linhas mascaradas. Preservar referências ao texto tratado. Um frame observado não confirma a causa raiz.
