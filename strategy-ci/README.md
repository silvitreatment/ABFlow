# CI репозитория стратегий

В отдельном репозитории стратегии хранятся как манифест `strategy.json`, SQL-файлы и `fixtures.json`. За основу можно взять [example](example/). Для каждой новой версии увеличивайте `version`.

Шаблон [github-actions.yml](github-actions.yml) можно скопировать в `.github/workflows/validate-and-publish.yml` репозитория стратегий. Задайте `ABFLOW_REPOSITORY` и `ABFLOW_REF` в Variables. Для приватного ABFlow понадобится `ABFLOW_READ_TOKEN` с доступом на чтение. В окружении `strategy-production` задайте секрет `ABFLOW_PUBLISH_DSN` для роли `abflow_publisher` и настройте доступ исполнителя CI к PostgreSQL. В примере публикация запускается после проверки ветки `main`.

## Локальная проверка

Для быстрой проверки запустите `ABFLOW_REFRESH_SECONDS=1 docker compose up --build --wait`. Можно проверить и собрать bundle примера отдельно командой `sbt ciBundle` из корня ABFlow. Python 3.10+ и `psycopg[binary]` нужны для обращения к БД.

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
SET active_version = 3, mode = 'enabled'
WHERE id = 'npv-cutoff';
SQL

python strategy-ci/strategy.py verify strategy-ci/example/fixtures.json /tmp/abflow-bundle.json --wait 15
```

Фикстуры сравнивают статус и JSON-ответ целиком. Каждой ручке нужен хотя бы один успешный сценарий с ID публикуемой стратегии, чтобы ответ фолбэка не мог скрыть ошибку исполнения. Утилита CI записывает версию и скрипты в одной транзакции и проверяет контрольную сумму при повторной публикации. Роль `abflow_publisher` получает права на вставку в реестр, поэтому её учётные данные предназначены для доверенного CI. Активация, переключение режима и откат выполняются отдельным обновлением строки реестра.

В [скрипте обработки](example/offer_processing.sql) `JOIN` связывает оффер с контекстом запроса. CTE `evaluated` вычисляет причину отказа по NPV или запрету комиссии. `array_agg` собирает идентификаторы в отсортированный массив, а `WITH ORDINALITY` назначает позиции при его разворачивании. Сначала идут одобренные офферы, внутри статуса сортировка идёт по убыванию NPV, при равном NPV — по ID.

## Стратегия случайного отказа BNPL

[random-rejection](random-rejection/) содержит манифест, SQL и сценарии API. Стратегия сохраняет исходный список продуктов. Обе ветки обработки меняют только BNPL и повторно проверяют условия применимости для прямого вызова `offer_processing`. В Control проверка `npv > cutoff_npv` и поиск оффера с нулевой комиссией выполняются независимо. Если нулевых офферов несколько, выбирается первый по `offer_id` в порядке сортировки `C`.

Для проверки обеих групп запустите отдельный локальный стенд с DCO-моком.

```bash
export ABFLOW_DCO_MOCK_KEY=octopus/random_reject_new
export ABFLOW_DCO_MOCK_TEST_PERCENT=50
ABFLOW_REFRESH_SECONDS=1 docker compose up --build --wait

python strategy-ci/strategy.py bundle strategy-ci/random-rejection/strategy.json /tmp/abflow-random-rejection.json
python strategy-ci/strategy.py check-sql /tmp/abflow-random-rejection.json
python strategy-ci/strategy.py publish /tmp/abflow-random-rejection.json

docker compose exec -T postgres psql -U abflow_admin -d abflow -v ON_ERROR_STOP=1 <<'SQL'
UPDATE registry.sql_strategies
SET active_version = 1, mode = 'enabled'
WHERE id = 'random-rejection';
SQL

python strategy-ci/strategy.py verify strategy-ci/random-rejection/fixtures.json /tmp/abflow-random-rejection.json --wait 15
```

Для `check-sql` и `publish` используйте локальные DSN из примера выше. Мок вычисляет стабильную группу по ключу эксперимента и `ssoId` и отдаёт её через `dco_results`. При доле 50% `fixture-test-1` попадает в Test, а `fixture-control-2` в Control. При выключенном моке, отсутствующем результате DCO или значении, отличном от `test`, исполняется Control.

Для проверки в GitHub Actions задайте одноимённые Variables `ABFLOW_DCO_MOCK_KEY` и `ABFLOW_DCO_MOCK_TEST_PERCENT`. Они применяются только при запуске одноразового стенда в задании `verify`. Режим стратегии задаётся отдельно в реестре каждой БД. Публикация новой стратегии создаёт её в режиме `disabled`.
