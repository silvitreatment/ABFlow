#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ ! -e .env && -z "${ABFLOW_PUBLICATION_TOKEN:-}" ]]; then
  token=$(openssl rand -hex 32)
  (umask 077; set -C; printf 'ABFLOW_PUBLICATION_TOKEN=%s\n' "$token" > .env)
  echo 'Ключ издателя сохранён в .env'
fi

docker compose config --quiet
docker compose build abflow frontend
docker compose up -d --no-build --wait --wait-timeout 150
echo "Редактор http://$(docker compose port frontend 80)/"
echo "API http://$(docker compose port abflow 8080)/health/ready"
