# Запуск и обслуживание

## Запуск в контейнерах

Из корня проекта запустите `./scripts/deploy.sh`. [Порты и ключ издателя](../README.md#быстрый-запуск) · [Схемы CI и развёртывания](deployment.md)

## Сборка и запуск без контейнеров приложения

Для сборки из корня проекта нужны JDK 21, sbt и Python 3.10+.

```bash
sbt build
docker compose up -d --wait postgres
sbt runDev
# В другом терминале
curl -fsS http://localhost:8080/health/ready
```

Команда `build` компилирует модули, запускает тесты и проверку примера стратегии, затем собирает `target/dist/`. Для запуска готовой сборки из корня проекта можно использовать `java -cp 'target/dist/*' abflow.Main --env=dev`.

Чтобы открыть редактор, установите Node.js версии 20.19+ в линейке Node 20 либо 22.12+ и выполните команды в другом терминале.

```bash
cd admin-ui
npm ci
npm run dev
```

Редактор откроется на [127.0.0.1:5173](http://127.0.0.1:5173/). Для production-сборки интерфейса используйте `npm run build`, для её локального просмотра — `npm run preview`. Чтобы примеры начали участвовать в принятии решений, опубликуйте и активируйте их по [инструкции CLI](../strategy-ci/README.md).

| Команда sbt | Назначение |
|---|---|
| `projects` | Показывает `service`, `db`, `strategy-ci` и корневой агрегатор |
| `check` | Компилирует модули и запускает тесты |
| `build` | Выполняет проверки и собирает JAR с зависимостями |
| `runDev`, `runTest`, `runProd` | Запускает сервис с профилем `dev`, `test` или `prod` |
| `db/package` | Собирает модуль настроек БД вместе с ролями и SQL-миграциями |
| `ciBundle` | Проверяет пример из `strategy-ci` и формирует `strategy-ci/target/example-bundle.json` |

### PostgreSQL

`docker compose up --build --wait` собирает образы API и редактора и запускает их вместе с PostgreSQL. На пустом томе [скрипт инициализации](../db/docker/010-init.sh) создаёт роли и применяет все файлы из [db/migrations](../db/migrations/) по номеру в одной транзакции.

Для базы со старой схемой, в которой уже применена `002_cutoff_and_workspace.sql`, остановите сервис и публикацию стратегий и один раз выполните переход от имени администратора PostgreSQL. Скрипт сохраняет стратегии, версии и настройки Cutoff. После перехода запустите новую сборку сервиса и используйте обновлённую утилиту публикации.

```bash
docker compose cp db/upgrade_from_legacy.sql postgres:/opt/abflow/upgrade_from_legacy.sql
docker compose exec -T postgres psql -U abflow_admin -d abflow -v ON_ERROR_STOP=1 \
  -f /opt/abflow/upgrade_from_legacy.sql
```

Для базы, где уже применены миграции `001`–`017`, остановите сервис и примените `018` от имени администратора PostgreSQL. Миграция очищает временные строки обработки и отзывает общий доступ к `set_config` в этой базе, чтобы SQL стратегии не мог сменить `RequestId` во время запроса.

```bash
docker compose exec -T postgres psql -U abflow_admin -d abflow -v ON_ERROR_STOP=1 --single-transaction \
  -f /opt/abflow/migrations/018_request_id_isolation.sql
```

Для базы с миграцией `018` примените `019`, чтобы включить сохранение из редактора.

```bash
docker compose exec -T postgres psql -U abflow_admin -d abflow -v ON_ERROR_STOP=1 --single-transaction \
  -f /opt/abflow/migrations/019_strategy_editor_data.sql
```

### Профили и настройки

Параметры приложения находятся в [service/reference.conf](../service/src/main/resources/reference.conf), параметры подключения — в [db/reference.conf](../db/src/main/resources/reference.conf). [Профили](../service/src/main/resources/environments) загружаются при запуске. `dev` содержит адрес и учётные данные локального Compose. `test` слушает `127.0.0.1:18080`. `prod` используется по умолчанию и получает JDBC URL и пароли обеих ролей из конфигурации.

Параметры можно переопределять через переменные окружения, внешний HOCON или свойства JVM. Профиль выбирается аргументом `--env=…` или переменной `ABFLOW_ENV`. Аргумент имеет приоритет. Для запуска с внешним файлом используйте следующую команду.

```bash
sbt -Dconfig.file=/path/to/abflow.conf runProd
```

| Переменная | Значение по умолчанию |
|---|---:|
| `ABFLOW_REFRESH_SECONDS` / `ABFLOW_MAX_SNAPSHOT_AGE_SECONDS` | 120 / 300 с |
| `ABFLOW_CLEANUP_INTERVAL_SECONDS` / `ABFLOW_CLEANUP_RETENTION_SECONDS` | 30 / 180 с |
| `ABFLOW_CLEANUP_BATCH_SIZE` / `ABFLOW_CLEANUP_TIMEOUT_MS` | 1000 / 5000 мс |
| `ABFLOW_CUTOFF_LOOKUP_TIMEOUT_MS` | 500 мс |
| `ABFLOW_CUTOFF_FALLBACK` | 0 |
| `ABFLOW_STATEMENT_TIMEOUT_MS` / `ABFLOW_TRANSACTION_TIMEOUT_MS` | 2000 / 30000 мс |
| `ABFLOW_DECISION_TIMEOUT_MS` / `ABFLOW_REGISTRY_LOAD_TIMEOUT_MS` | 4500 / 3000 мс |
| `ABFLOW_HTTP_HOST` / `ABFLOW_PORT` | `0.0.0.0` / `8080` вне профиля `test` |
| `ABFLOW_MAX_OFFERS` / `ABFLOW_MAX_PRODUCT_ROWS` | 1000 / 1000 |
| `ABFLOW_SHADOW_QUEUE_CAPACITY` / `ABFLOW_SHADOW_WORKERS` | 128 / 2 |
| `ABFLOW_DB_CONNECT_TIMEOUT_SECONDS` / `ABFLOW_DB_SOCKET_TIMEOUT_SECONDS` | 3 / 15 с |
| `ABFLOW_REGISTRY_POOL_SIZE` / `ABFLOW_REGISTRY_ACQUISITION_TIMEOUT_MS` | 2 / 3000 мс для ожидания соединения |
| `ABFLOW_MAX_RUNTIME_CONNECTIONS` | 8 |
| `ABFLOW_DCO_MOCK_KEY` / `ABFLOW_DCO_MOCK_TEST_PERCENT` | Пустой ключ / 0% |

В Compose `ABFLOW_PORT` задаёт порт хоста, а само приложение слушает 8080. `ABFLOW_COMPOSE_JDBC_URL` позволяет подключить контейнер к другой БД.

Для сохранения стратегий из редактора задайте сервису `ABFLOW_PUBLICATION_TOKEN` и `ABFLOW_PUBLISHER_PASSWORD`. В режиме `sbt runDev` экспортируйте обе переменные в терминале запуска. Для локальной БД стандартный пароль издателя — `local-publisher`. Пользователь вводит ключ после проверок и нажимает «Войти». Пароль роли `abflow_publisher` используется только сервером. Новые версии записываются в реестр и доступны для отдельной активации.

Vite проксирует пути `/admin/*`, `/health/*` и `/v2/*` на `http://127.0.0.1:8080`. Для другого адреса задайте `ABFLOW_ADMIN_API_TARGET` процессу Vite. При размещении собранного интерфейса настройте проксирование маршрута публикации к сервису через HTTPS. Маршрут синтетического трафика регистрируется только в профиле `dev`.

`GET /health/ready` возвращает `503`, пока снимок реестра отсутствует или устарел. В это время обе ручки обслуживают запросы через фолбэк.

## Демо-трафик и DBeaver

Для локального PostgreSQL укажите в DBeaver хост `127.0.0.1`, порт `5432` и базу `abflow`. Административные команды примеров используют роль `abflow_admin` с локальным паролем `local-admin`, если его не переопределяли. При нестандартном `ABFLOW_POSTGRES_PORT` используйте порт хоста из Compose.

[Скрипт наполнения и генератор](../demo/README.md) добавляют демонстрационные пороги Cutoff и отправляют связанные пары `product_selection` и `offer_processing`. В профиле `dev` экран **«Демо-трафик»** показывает продукты, решения по офферам, статус, длительность и JSON обоих вызовов. В DBeaver те же данные можно открыть в `demo.strategy_traffic` и связать вызовы по `flow_id`. Обычные клиентские вызовы сервис в эту таблицу не пишет.

## Диагностика

| Симптом | Что проверить |
|---|---|
| Readiness возвращает 503 | Доступность PostgreSQL, JDBC URL, учётные данные роли реестра и наличие таблиц. Ищите сообщение `Load published strategies` в логе сервиса |
| Readiness возвращает 200, но получен `fallback` | Проверьте `mode`, `active_version`, включённые скрипты и применимость к запросу. Дождитесь обновления снимка после изменения БД. Ошибки SQL и дедлайна записываются с `requestId` |
| В ответе неожиданный Cutoff | Сверьте UUID точки, канал, интерфейс и тип продукта. Проверьте правила и входной `cutoffNpv` по [порядку поиска](architecture.md#cutoff) |
| Локальные проверки зелёные, а ответ отличается от ожидаемого | Запустите `strategy.py verify` против нужного стенда и сверьте версию, режим, Cutoff и конфигурацию DCO |
| Сохранение версии возвращает 401 или 503 | При 401 сверьте ключ публикации. При 503 проверьте переменные публикации, подключение к БД и применение миграции 019 |
| Экран демо-трафика пуст или недоступен | Проверьте профиль `dev`, выполнение `demo/seed.sql` после создания ролей, запуск генератора и прокси Vite |
