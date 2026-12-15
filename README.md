# Bug Detective

Aplicação local para investigar bugs Java. A versão 0.2.0 interpreta stack traces, organiza exceções e classifica chamadas. A consulta ao código usa uma revisão Git autorizada. O resultado descreve evidências e não comprova a causa do bug.

## Primeira investigação

1. Cadastre o projeto e seus pacotes Java em **Projetos**. Selecione **Usar Git** para registrar a revisão.
2. Em **Investigações**, crie o caso, use **Anexar stack trace** e clique em **Interpretar stack trace**. O botão **Iniciar** apenas altera o estado do caso.
3. Selecione uma exceção ou filtre os frames. Use **Original** para conferir a evidência e **Ver código** quando houver uma linha verificada.
4. Para aplicar configurações novas, clique em **Reprocessar**. O histórico conserva a análise anterior.

Consulte os [exemplos de análise](docs/analysis-ui.md), a [matriz Java legado](docs/legacy-java-scenarios.md), o [contrato HTTP](docs/analysis-api.md) e a [arquitetura](docs/architecture.md). Os relatórios de [Fase 1](docs/phase-one-validation.md) e [Fase 2](docs/phase-two-validation.md) descrevem a cobertura.

**Uso local.** Mantenha API e frontend em loopback. Não há login. Autorize apenas diretórios permitidos e remova dados privados antes de anexar logs. O mascaramento é parcial. A aplicação não envia código para serviços de IA.

## Fase 3 em planejamento

O [plano da versão 0.3.0](docs/phase-three.md) organiza 20 etapas de análise estática e grafo. A [especificação 3.1](docs/source-index.md) define os contratos e exemplos de teste. A [descoberta de módulos da 3.2](docs/project-discovery.md) identifica estruturas Java no backend. A [leitura por revisão da 3.3](docs/revision-sources.md) fornece lotes de fontes do commit selecionado. O [modelo de domínio da 3.4](docs/source-symbols.md) distingue declarações por índice, módulo, arquivo, tipo e assinatura. O [parser da 3.5](docs/java-source-parser.md) gera árvores sintáticas por arquivo.

O [extrator da 3.6](docs/java-types.md) identifica tipos e relações de herança e implementação. O [catálogo da 3.7](docs/java-methods.md) permite localizar métodos e construtores por linha. A [etapa 3.8](docs/java-attributes.md) identifica atributos, anotações e pontos de injeção explícitos.

A [etapa 3.9](docs/java-flow.md) identifica o contexto de condições, exceções e retornos. A [etapa 3.10](docs/java-calls.md) identifica chamadas, receptores e argumentos. A [etapa 3.11](docs/java-symbol-resolution.md) resolve símbolos e sobrecargas por módulo. A indexação ainda não está disponível na interface.

## Execução local

Use Bash, OpenSSL, JDK 21, Docker com Compose e Node 22.12+ com npm. O Gradle Wrapper acompanha o projeto. A primeira execução precisa de internet para baixar dependências.

Se o Node do sistema for antigo, instale uma versão isolada na raiz do projeto uma única vez.

```bash
npm install --prefix .tools node@22 npm@11
```

Na raiz, execute em dois terminais separados.

```bash
export BUG_DETECTIVE_SOURCE_ROOT="$PWD"
./dev-backend.sh
```

```bash
./dev-frontend.sh
```

Abra [a interface](http://127.0.0.1:5173), [a saúde da API](http://127.0.0.1:8080/actuator/health) ou [o Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). Consulte o [guia da API de projetos](docs/projects.md) para configurar o diretório autorizado e usar o token CSRF.

O primeiro script cria um arquivo local .env com senha aleatória quando ausente, inicia o banco e executa o backend. Preserve esse arquivo enquanto usar o volume. Se optar por configurar manualmente, use DB_PASSWORD com valor alfanumérico sem aspas. Nunca versione o .env.

O segundo script usa o Node local quando disponível e instala as dependências se o Vite estiver ausente. Após atualizar o lockfile, execute npm ci em frontend com o Node compatível.

Encerre os servidores com Ctrl+C nos respectivos terminais e execute `docker compose stop db` na raiz. O volume mantém os dados.

## IntelliJ e VS Code

No IntelliJ, vincule backend/build.gradle.kts ao Gradle Wrapper com Java 21. Execute BugDetectiveApplication com o diretório de trabalho na raiz do repositório e o argumento de programa `--spring.config.import=file:./.env[.properties]`. Use um .env local com DB_PASSWORD correspondente ao volume e BUG_DETECTIVE_SOURCE_ROOT apontando para uma raiz absoluta autorizada. Inicie o banco com `docker compose up -d --wait db` na raiz. Não envie o .env ao Git.

No VS Code, abra frontend e execute `../dev-frontend.sh`. Ao preferir o script de backend, exporte a raiz na sessão antes de iniciá-lo, pois dev-backend.sh lê somente DB_PASSWORD do .env. O exemplo acima autoriza o diretório do próprio projeto.

## Validação

```bash
(cd backend && ./gradlew build)
export PATH="$PWD/.tools/node_modules/.bin:$PATH"
(cd frontend && npm ci && npm test && npm run build)
```

Para executar o fluxo de navegador em ambiente isolado após os builds, rode `python3 scripts/validate-phase-one.py` e depois `python3 scripts/validate-phase-one.py --analysis` mantendo o PATH acima. Requer Python 3, Google Chrome, Docker e acesso ao npm. Consulte o [roteiro de validação](docs/phase-one-validation.md) antes de executar.

Com os dois serviços ativos, `curl -fsS http://127.0.0.1:5173/actuator/health` deve retornar status UP.

Consulte [a arquitetura](docs/architecture.md) e [a infraestrutura local](infrastructure/README.md).

Consulte o [guia da API de investigações](docs/investigations.md) para cadastrar, filtrar, mudar o estado e arquivar investigações.

## Navegação local

Abra [Início](http://127.0.0.1:5173/), [Projetos](http://127.0.0.1:5173/projetos) ou [Investigações](http://127.0.0.1:5173/investigacoes). O Vite encaminha as consultas ao backend local. Em outro servidor, configure o retorno de index.html para as rotas do React e preserve o proxy da API. A barra lateral lembra a preferência de recolhimento. No celular, feche o menu selecionando uma página ou pressionando Esc.

O cliente em frontend/src/services/http.ts obtém o token CSRF antes das escritas, usa o cookie da mesma origem e mantém os erros de campo do ProblemDetail.

## Dashboard

Abra o [Dashboard](http://127.0.0.1:5173/dashboard) pelo menu ou pela página inicial.

A consulta retorna activeProjects, investigations (created, inProgress, completed, cancelled) e recent (até cinco investigações ordenadas por criação). O total soma os quatro estados. Projetos arquivados ficam fora do indicador de projetos ativos. Suas investigações continuam no histórico até serem arquivadas individualmente. Uma investigação concluída não implica diagnóstico confirmado.

Use os cartões e a legenda para abrir as listas. O filtro de estado aparece na URL e pode ser removido em Limpar filtro. A página consulta a API a cada minuto enquanto visível e também pelo botão Atualizar. Se uma atualização falhar, o painel mantém os últimos dados disponíveis com um aviso.
