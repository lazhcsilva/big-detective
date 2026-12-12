# PostgreSQL local

O compose.yaml na raiz publica o PostgreSQL 17 somente em 127.0.0.1 na porta 5434. O volume postgres_data pertence ao projeto Compose. O Flyway aplica migrações de backend/src/main/resources/db/migration na inicialização da API.

Use `docker compose ps` para conferir o estado e `docker compose logs db` para diagnosticar a inicialização. Alterar DB_PASSWORD no .env não troca a senha de um volume já inicializado.
