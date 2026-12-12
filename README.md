# Bug Detective

Base local para investigação de bugs Java. A interface inclui início, projetos e investigações. Projetos permite cadastro, edição, arquivamento e registro de versões. Investigações permite cadastrar casos, editar relatos, acompanhar estados e anexar stack traces. O indicador no cabeçalho consulta a saúde da API a cada 30 segundos e permite verificação manual.

## Fase 1 • Gestão de investigações

O fluxo disponível cobre projeto, versão, relato, anexos, estados e dashboard. A interpretação automática começa na Fase 2. Consulte o [relatório de validação](docs/phase-one-validation.md), o [guia de anexos](docs/stack-traces.md) e a [arquitetura](docs/architecture.md).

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

Para executar o fluxo de navegador em ambiente isolado após os builds, rode `python3 scripts/validate-phase-one.py` mantendo o PATH acima. Requer Python 3, Google Chrome, Docker e acesso ao npm. Consulte o [roteiro de validação](docs/phase-one-validation.md) antes de executar.

Com os dois serviços ativos, `curl -fsS http://127.0.0.1:5173/actuator/health` deve retornar status UP.

Consulte [a arquitetura](docs/architecture.md) e [a infraestrutura local](infrastructure/README.md).

Consulte o [guia da API de investigações](docs/investigations.md) para cadastrar, filtrar, mudar o estado e arquivar investigações.

## Navegação local

Abra [Início](http://127.0.0.1:5173/), [Projetos](http://127.0.0.1:5173/projetos) ou [Investigações](http://127.0.0.1:5173/investigacoes). O Vite encaminha as consultas ao backend local. Em outro servidor, configure o retorno de index.html para as rotas do React e preserve o proxy da API. A barra lateral lembra a preferência de recolhimento. No celular, feche o menu selecionando uma página ou pressionando Esc.

O cliente em frontend/src/services/http.ts obtém o token CSRF antes das escritas, usa o cookie da mesma origem e mantém os erros de campo do ProblemDetail.

## Dashboard

Abra o [Dashboard](http://127.0.0.1:5173/dashboard) pelo menu ou pela página inicial. Após atualizar o código da etapa 1.9, reinicie o backend para registrar GET /api/v1/dashboard. Não há nova migração.

A consulta retorna activeProjects, investigations (created, inProgress, completed, cancelled) e recent (até cinco investigações ordenadas por criação). O total soma os quatro estados. Projetos arquivados ficam fora do indicador de projetos ativos. Suas investigações continuam no histórico até serem arquivadas individualmente. Uma investigação concluída não implica diagnóstico confirmado.

Use os cartões e a legenda para abrir as listas. O filtro de estado aparece na URL e pode ser removido em Limpar filtro. A página consulta a API a cada minuto enquanto visível e também pelo botão Atualizar. Se uma atualização falhar, o painel mantém os últimos dados disponíveis com um aviso.
