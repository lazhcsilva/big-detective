# Bug Detective

Base local para investigação de bugs Java. A tela inicial consulta o Spring Boot Actuator pelo proxy do Vite. O indicador inclui o estado da conexão com PostgreSQL. O cadastro de projetos está disponível via API. A tela de gerenciamento, a indexação e o diagnóstico serão implementados nas próximas etapas.

## Execução local

Use Bash, OpenSSL, JDK 21, Docker com Compose e Node 22.12+ com npm. O Gradle Wrapper acompanha o projeto. A primeira execução precisa de internet para baixar dependências.

Se o Node do sistema for antigo, instale uma versão isolada na raiz do projeto uma única vez.

```bash
npm install --prefix .tools node@22 npm@11
```

Na raiz, execute em dois terminais separados.

```bash
./dev-backend.sh
```

```bash
./dev-frontend.sh
```

Abra [a interface](http://127.0.0.1:5173), [a saúde da API](http://127.0.0.1:8080/actuator/health) ou [o Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html). Consulte o [guia da API de projetos](docs/projects.md) para configurar o diretório autorizado e usar o token CSRF.

O primeiro script cria um arquivo local .env com senha aleatória quando ausente, inicia o banco e executa o backend. Preserve esse arquivo enquanto usar o volume. Se optar por configurar manualmente, use DB_PASSWORD com valor alfanumérico sem aspas. Nunca versione o .env.

O segundo script usa o Node local quando disponível e instala as dependências se o Vite estiver ausente. Após atualizar o lockfile, execute npm ci em frontend com o Node compatível.

Encerre os servidores com Ctrl+C nos respectivos terminais e execute `docker compose stop db` na raiz. O volume mantém os dados.

## Validação

```bash
(cd backend && ./gradlew build)
export PATH="$PWD/.tools/node_modules/.bin:$PATH"
(cd frontend && npm ci && npm test && npm run build)
```

Com os dois serviços ativos, `curl -fsS http://127.0.0.1:5173/actuator/health` deve retornar status UP.

Consulte [a arquitetura](docs/architecture.md) e [a infraestrutura local](infrastructure/README.md).

Consulte o [guia da API de investigações](docs/investigations.md) para cadastrar, filtrar, mudar o estado e arquivar investigações.
