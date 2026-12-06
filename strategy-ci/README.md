# CI репозитория стратегий

В отдельном репозитории стратегии хранятся как манифест `strategy.json`, SQL-файлы и `fixtures.json`. За основу можно взять [example](example/). Для каждой новой версии увеличивайте `version`.

Шаблон [github-actions.yml](github-actions.yml) можно скопировать в `.github/workflows/validate-and-publish.yml` репозитория стратегий. Задайте `ABFLOW_REPOSITORY` и `ABFLOW_REF` в Variables. Для приватного ABFlow понадобится `ABFLOW_READ_TOKEN` с доступом на чтение. В окружении `strategy-production` задайте секрет `ABFLOW_PUBLISH_DSN` для роли `abflow_publisher` и настройте доступ исполнителя CI к PostgreSQL. В примере публикация запускается после проверки ветки `main`.

## Локальная проверка

Запустите ABFlow через Compose. Python 3.10+ и `psycopg[binary]` нужны для обращения к БД.

```bash
python3 -m venv .strategy-venv
source .strategy-venv/bin/activate
pip install 'psycopg[binary]>=3.2,<4'

python strategy-ci/strategy.py bundle strategy-ci/example/strategy.json /tmp/abflow-bundle.json

export ABFLOW_RUNTIME_DSN='postgresql://abflow_runtime:local-runtime@127.0.0.1:5432/abflow'
python strategy-ci/strategy.py check-sql /tmp/abflow-bundle.json

export ABFLOW_PUBLISH_DSN='postgresql://abflow_publisher:local-publisher@127.0.0.1:5432/abflow'
python strategy-ci/strategy.py publish /tmp/abflow-bundle.json

docker compose exec -T postgres psql -U abflow_admin -d abflow <<'SQL'
UPDATE registry.sql_strategies
SET active_version = 1, mode = 'enabled'
WHERE id = 'npv-cutoff';
SQL

python strategy-ci/strategy.py verify strategy-ci/example/fixtures.json /tmp/abflow-bundle.json --wait 15
```

Фикстуры сравнивают статус и JSON-ответ целиком. Каждой ручке нужен хотя бы один успешный сценарий с ID публикуемой стратегии, чтобы ответ фолбэка не мог скрыть ошибку исполнения. Публикация хранит версию в БД. Активация, переключение режима и откат выполняются отдельным обновлением строки реестра.
