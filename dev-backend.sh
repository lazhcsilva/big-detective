#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
if [ ! -f .env ]; then
    (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env)
fi
export DB_PASSWORD="$(sed -n 's/^DB_PASSWORD=//p' .env)"
docker compose up -d --wait db
cd backend
exec ./gradlew bootRun
