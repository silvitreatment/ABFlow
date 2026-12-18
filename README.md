# ABFlow

<img width="513" height="675" alt="image" src="https://github.com/user-attachments/assets/14753d4e-d553-415e-9ad8-5ab09c211116" />
<img width="1470" height="801" alt="image" src="https://github.com/user-attachments/assets/ae4b9453-aca3-45e3-8bc8-db823b627e42" />


ABFlow выбирает продукты для заявки и обрабатывает офферы через версионируемые SQL-стратегии. Scala 3 и ZIO отвечают за сценарии и жизненный цикл сервиса, Tapir описывает HTTP-контракты, Doobie исполняет запросы в PostgreSQL 17.

Для разработки стратегий есть [локальный редактор на React и TypeScript](admin-ui/README.md).

## Сборка и запуск

Для сборки из корня проекта нужны JDK 21, sbt и Python 3.10+.

```bash
sbt build
docker compose up -d --wait postgres
sbt runDev
# В другом терминале
curl -fsS http://localhost:8080/health/ready
```

Команда `build` компилирует модули, запускает тесты и проверку примера стратегии, затем собирает `target/dist/`. Для запуска готовой сборки из корня проекта можно использовать `java -cp 'target/dist/*' abflow.Main --env=dev`.

| Команда sbt | Назначение |
|---|---|
| `projects` | Показывает `service`, `db`, `strategy-ci` и корневой агрегатор |
| `check` | Компилирует модули и запускает тесты |
| `build` | Выполняет проверки и собирает JAR с зависимостями |
| `runDev`, `runTest`, `runProd` | Запускает сервис с профилем `dev`, `test` или `prod` |
| `db/package` | Собирает модуль настроек БД вместе с ролями и SQL-миграциями |
| `ciBundle` | Проверяет пример из `strategy-ci` и формирует `strategy-ci/target/example-bundle.json` |

### PostgreSQL

`docker compose up --build --wait` собирает образ сервиса и запускает его вместе с PostgreSQL. На пустом томе [скрипт инициализации](db/docker/010-init.sh) создаёт роли и применяет все файлы из [db/migrations](db/migrations/) по номеру в одной транзакции.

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

### Профили и настройки

Параметры приложения находятся в [service/reference.conf](service/src/main/resources/reference.conf), параметры подключения — в [db/reference.conf](db/src/main/resources/reference.conf). [Профили](service/src/main/resources/environments) загружаются при запуске. `dev` содержит адрес и учётные данные локального Compose. `test` слушает `127.0.0.1:18080`. `prod` используется по умолчанию и получает JDBC URL и пароли обеих ролей из конфигурации.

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

В Compose `ABFLOW_PORT` задаёт порт хоста, а само приложение слушает 8080. `ABFLOW_COMPOSE_JDBC_URL` позволяет подключить контейнер к другой БД.

`GET /health/ready` возвращает `503`, пока снимок реестра отсутствует или устарел. В это время обе ручки обслуживают запросы через фолбэк.

## HTTP V2

Обе ручки принимают необязательный заголовок `X-Request-Id` в формате UUID. Сервис генерирует его при отсутствии заголовка.

```json
{
  "amount": 1000,
  "interface": {"name": "Dolyame", "channel": "Online"},
  "productTypes": ["BNPL", "RPK"],
  "additionalFields": {"allow_client_commission": "true"}
}
```

`POST /v2/product_selection` принимает такую заявку и возвращает `products`, `partner` и `strategy.strategyId`. Если `productTypes` отсутствует, рассматриваются все поддерживаемые продукты. Интерфейс принимает варианты `Dolyame`, `DB`, `Shopping` и `TInstallment`. Для последних трёх в объекте интерфейса обязателен `ssoId`.

```json
{
  "strategyId": "npv-cutoff",
  "ssoId": "fixture",
  "bnplOffers": [{"offerId": "bnpl-1", "npv": 20}],
  "rpkOffers": [{"offerId": "rpk-1", "maxTerm": 12}]
}
```

`POST /v2/offer_processing` принимает ID из предыдущего ответа и возвращает офферы в исходных группах и порядке. Группы соответствуют `BNPL`, `POS`, `RPK`, `BNPL_BROKER`, `POS_BROKER`, `CREDIT_CARD`. Решение добавляет `status` (`AGR` или `REJ`), опциональные `order` и `rejectReason`. Офферы, которых SQL не вернул, сохраняются без оценки. ID офферов должны быть непустыми и уникальными в запросе.

Запросные DTO партнёра пока принимаются как JSON. Из переданных полей `pointId`, `pointName` и `isBnplMultiOffer` строится `PartnerResponseV2`. При их отсутствии ответ содержит пустые строки и `false`. `shoppingPosOffersMeta` предусмотрено в ответе, заполнение этого поля ждёт правил замены Shopping POS. DCO по умолчанию возвращает пустой объект. Для локальных A/B-проверок можно настроить [DCO-мок](strategy-ci/README.md#стратегия-случайного-отказа-bnpl); результат доступен SQL в `dco_results`. `testGroup` опускается.

### Выбор и фолбэки

- `product_selection` перебирает предикаты enabled-стратегий по времени создания скрипта. Первый истинный предикат, для которого успешно отработал этап выбора продуктов, определяет стратегию. При одинаковом времени используются ID стратегии, порядок и имя файла.
- `offer_processing` выполняет текущую enabled-версию стратегии, переданной в `strategyId`.
- Если применимая стратегия отсутствует, реестр устарел или истёк бюджет решения, выбор возвращает запрошенные типы без дополнительных ограничений. Обработка возвращает исходные офферы без статусов при недоступности выбранной стратегии или ошибке SQL. В обоих случаях `strategyId` равен `fallback`.
- Shadow-стратегии работают в отдельных SQL-сеансах. Их результаты пишутся в логи с RequestId, ID и версией. Если очередь shadow переполнена, сервис пишет предупреждение и продолжает обслуживать основные запросы.

## SQL-стратегии

В SQL доступны представления `context` и `offers` над рабочими таблицами `UNLOGGED`. Сервис устанавливает `RequestId` на время транзакции. PostgreSQL RLS разрешает чтение и изменение рабочих строк с этим ID, а представление `offers` связывает офферы с контекстом по тому же ключу. Параллельные запуски с одинаковым `RequestId` выполняются по очереди в пределах таймаутов запроса.

Записи обработки откатываются при завершении сеанса. PostgreSQL ограничивает время жизни рабочей транзакции. Фоновая очистка каждые 30 секунд запускает из [Doobie-репозитория](service/src/main/scala/abflow/strategy/execution/cleanup/postgres/RequestCleanupRepositoryImpl.scala) пакетный запрос с `SKIP LOCKED`. Запрос удаляет записи старше 3 минут и возвращает два счётчика.

| Тип скрипта | Результат |
|---|---|
| `IS_APPLICABLE` | Ровно одна строка с `applicable BOOLEAN` |
| `PRODUCT_SELECTION` | Строки с `product_type TEXT` и опциональными `tariff_id`, `term`, `term_type`, `min_amount`, `max_amount`, `cutoff`, `min_client_commission`, `max_client_commission`, `min_loan_interest_rate`, `max_loan_interest_rate` |
| `OFFER_PROCESSING` | Строки с `offer_id TEXT` и опциональными `status TEXT`, `order_position INTEGER`, `reject_reason TEXT`. Причина допустима для `REJ` |

Каждый скрипт содержит один запрос, возвращающий строки. Сервис открывает курсор и считывает на одну строку больше установленного лимита, чтобы обнаружить его превышение. Скрипты стадий выбора и обработки исполняются по `execution_order`, времени создания и ID записи. В обработке следующий скрипт видит текущие решения в `offers`. Строка результата задаёт решение для указанного оффера целиком, включая пустые поля. Сервис применяет результат только после успешного выполнения всех скриптов стадии.

### Cutoff

До исполнения стратегии сервис читает актуальные правила из PostgreSQL. В пределах запроса он загружает правила точки один раз для каждого типа продукта. Если хотя бы для одного продукта правило точки отсутствует или недоступно, сервис одним запросом читает продуктовые и глобальный пороги. Входной порог применяется отдельно к каждому офферу. Каналы нормализуются, например `Online` становится `ONLINE`.

1. Интерфейс + точка продаж + канал + тип продукта.
2. Точка продаж + канал + тип продукта.
3. Точка продаж + тип продукта.
4. Тип продукта.
5. `cutoffNpv` из входного оффера, если передан.
6. Значение из `partner_settings.cutoff_npv_default`. Начальное значение — 0.
7. Настройка `ABFLOW_CUTOFF_FALLBACK`, когда значения на предыдущих уровнях отсутствуют или недоступны.

Доступные типы для настроек Cutoff заданы в миграции по исходному DDL. Типы без записи применяют входное или глобальное значение.

### Публикация и управление версиями

В [strategy-ci](strategy-ci/README.md) лежат утилита, шаблон workflow для отдельного репозитория и пример стратегии с тестовыми запросами. Редактор проверяет SQL и файлы стратегии в браузере перед экспортом. Для сравнения HTTP-ответов со сценариями можно запустить `strategy.py verify` на локальном стенде. Workflow собирает и публикует стратегию в реестр при обновлении `main`. Повторная публикация того же содержимого допускается, изменение уже опубликованной версии отклоняется.

На локальном стенде после публикации `npv-cutoff` можно переключать режим и версию через SQL.

```sql
UPDATE registry.sql_strategies
SET active_version = 3, mode = 'shadow'
WHERE id = 'npv-cutoff';

UPDATE registry.sql_strategies SET mode = 'enabled' WHERE id = 'npv-cutoff';
UPDATE registry.sql_strategies SET mode = 'disabled' WHERE id = 'npv-cutoff';

-- Версия должна быть опубликована заранее.
UPDATE registry.sql_strategies
SET active_version = 1, mode = 'enabled'
WHERE id = 'npv-cutoff';
```

После запуска и затем каждые 2 минуты сервис загружает из реестра активные версии вместе со скриптами, опубликованными через CI. Снимок меняется атомарно после успешного чтения. Чтение реестра, загрузка Cutoff и очистка имеют отдельные бюджеты времени и до двух повторов при временной ошибке PostgreSQL. SQL самой стратегии выполняется в пределах таймаутов запроса. Уже начатый HTTP-запрос использует снимок, взятый в начале обработки.

## Модули

- [service](service/) — сценарии сервиса и HTTP API. В [decision](service/src/main/scala/abflow/decision/) находятся выбор продуктов, обработка офферов и shadow-воркеры. [Cutoff](service/src/main/scala/abflow/cutoff/), [DCO](service/src/main/scala/abflow/dco/) и [HTTP V2](service/src/main/scala/abflow/http/v2/) имеют свои пакеты.
- [strategy](service/src/main/scala/abflow/strategy/) — модели SQL-стратегий, реестр и исполнитель. Синхронизация лежит в `strategy.registry`, очистка рабочих таблиц — в `strategy.execution.cleanup`. SQL-репозитории находятся в пакетах `postgres` своих областей.
- [db](db/) — JDBC-подключения, пул чтения, транзакции, обработка ошибок БД и миграции PostgreSQL. [Схемы БД, ключи и права доступа](db/architecture/README.md).
- [admin-ui](admin-ui/) — редактор стратегий. Компоненты редактора SQL, фильтры, хранение черновиков, проверки и ZIP-экспорт находятся в [admin-ui/src/strategies](admin-ui/src/strategies/).
- [strategy-ci](strategy-ci/) — CLI для сборки, проверки и публикации стратегий. Сборка bundle, HTTP-сценарии и доступ к PostgreSQL находятся в [strategy_ci](strategy-ci/strategy_ci/).

`Main` связывает зависимости через `ZLayer`. Репозиторий исполнения передаёт SQL-операции в `RuntimeTransaction` из модуля `db`, где открывается соединение, применяются JDBC-таймауты и откатывается транзакция. Пул, синхронизация реестра, очистка и shadow-воркеры живут в `Scope` приложения. Тесты лежат рядом с соответствующими областями в дереве `service/src/test`.
