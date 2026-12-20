# Архитектура базы данных

Снимок схемы PostgreSQL 17 после применения миграций `001`–`019`. В базе три прикладные схемы, семь таблиц и два представления.

| Схема | Назначение | Хранение |
|---|---|---|
| `registry` | Метаданные стратегий, опубликованные версии и SQL-скрипты | Постоянные таблицы |
| `partner_settings` | Правила NPV Cutoff для продуктов и точек, глобальное значение | Постоянные таблицы |
| `strategy_runtime` | Контекст заявки, входные офферы и промежуточные решения | Рабочие таблицы `UNLOGGED` и представления с RLS на исходных таблицах |

## Физическая модель

[Открыть ER-диаграмму в SVG](schema.svg)

![Таблицы PostgreSQL с типами колонок, ключами и связями](schema.svg)

### Реестр стратегий

| Связь | Кардинальность и ключи |
|---|---|
| Стратегия → опубликованные версии | `1 : 0..N`. `sql_strategy_versions.strategy_id` ссылается на `sql_strategies.id`. Первичный ключ версии — `(strategy_id, version)`. |
| Стратегия → активная версия | `0..1 : 0..1`. Составной FK `sql_strategies.(id, active_version)` ссылается на `sql_strategy_versions.(strategy_id, version)` и связывает стратегию с её собственной версией. Для `shadow` и `enabled` активная версия обязательна. |
| Версия → скрипты | `1 : 0..N` на уровне БД. FK `sql_strategy_scripts.(strategy_id, version)` ссылается на версию. Имя файла уникально в пределах версии. Публикация требует по одному или больше включённых скриптов каждого из трёх типов. |

Скрипты имеют `IDENTITY`-ключ `id`. Тип скрипта выбирается из `IS_APPLICABLE`, `PRODUCT_SELECTION` и `OFFER_PROCESSING`. Для реестра выбираются включённые скрипты активных версий стратегий в режимах `shadow` и `enabled`. Порядок чтения из БД задают `execution_order`, `created_at` и `id` в пределах стратегии.

[Миграция 019](../migrations/019_strategy_editor_data.sql) добавляет поле `editor_data` типа JSONB для сценариев и фильтров редактора. Для версий из CLI оно может быть пустым. Контрольная сумма хранится в `sql_strategy_versions.checksum`. Утилита публикации записывает версию и скрипты одной транзакцией и сверяет контрольную сумму при повторной публикации. Активация меняет `sql_strategies.active_version` отдельно.

[DDL реестра](../migrations/003_strategy_versions.sql) · [DDL скриптов](../migrations/004_strategy_scripts.sql) · [Код публикации и проверки SQL](../../strategy-ci/strategy_ci/postgres.py)

### Правила Cutoff

`cutoff_npv_settings` хранит порог по составному ключу `(product_type, interface, channel, point_id)` с `UNIQUE NULLS NOT DISTINCT`. Правила поддерживают `BNPL` и `POS`. Для строк с указанным интерфейсом обязательны точка и канал. Допустимые пары — `DOLYAME` с `ONLINE` или `OFFLINE`, `SHOPPING` с `SHOPPING_POS`, `T_INSTALLMENT` с `TCB_ONLINE`. Значение `DB` существует в enum интерфейсов, а ограничение таблицы исключает правила с явно заданным `DB`.

Сервис выбирает значение в порядке убывания приоритета:

1. Тип продукта, точка, интерфейс и канал.
2. Тип продукта, точка и канал.
3. Тип продукта и точка.
4. Тип продукта.
5. `cutoffNpv` из входного оффера.
6. Глобальная строка из `cutoff_npv_default`. Ключ `singleton` допускает единственную строку с `TRUE`, миграция вставляет `0`.
7. Значение приложения `ABFLOW_CUTOFF_FALLBACK`.

Связи с рабочими таблицами реализует сервис. Он разбирает `strategy_context.point_id` как UUID для поиска правила и записывает рассчитанный порог в `strategy_offer.cutoff_npv`. Эти поля не образуют FK.

[DDL правил Cutoff](../migrations/006_cutoff_rules.sql) · [Сервис Cutoff](../../service/src/main/scala/abflow/cutoff/CutoffServiceImpl.scala)

### Рабочие таблицы и представления

- `strategy_context.id` — первичный ключ и `RequestId`.
- `strategy_offer.(id, offer_id)` — составной первичный ключ. Один контекст может иметь от нуля до многих офферов. Колонки `id` связывает запрос представления `offers`, FK между таблицами отсутствует. При чтении через `offers` видны только офферы с соответствующим контекстом.
- `context` возвращает колонки `strategy_context`. `offers` возвращает колонки `strategy_offer` через `JOIN strategy_context USING (id)`.
- Оба представления имеют `security_invoker = true`. К таблицам применяются права и RLS текущей роли.
- Рабочие таблицы не связаны внешними ключами с реестром стратегий и правилами Cutoff.

[Представления](../migrations/013_request_views.sql) · [Ключи и RLS после миграции 018](../migrations/018_request_id_isolation.sql)

## Пути доступа и транзакции

[Открыть схему исполнения в SVG](request-flow.svg)

![Публикация стратегий, подготовка запроса, транзакция исполнения и очистка](request-flow.svg)

1. Сервис читает локальный снимок реестра. При обработке офферов он рассчитывает Cutoff до открытия рабочего SQL-сеанса. Синхронизация реестра и чтение Cutoff используют пул `abflow_registry`.
2. Для каждого запуска репозиторий открывает соединение `abflow_runtime`, привязывает UUID через `SET LOCAL abflow.request_id` и вставляет контекст, затем офферы при их наличии. UUID приходит в `X-Request-Id` или генерируется сервисом.
3. Политика `request_scope` на обеих рабочих таблицах ограничивает строки по `id = RequestId`. С пустым или отсутствующим параметром строки скрыты. Повторные запуски с тем же UUID ждут освобождения первичного ключа контекста в пределах таймаутов.
4. Стратегия читает рабочие представления через курсор. Для обработки офферов сервис обновляет `status`, `order_position` и `reject_reason`, чтобы последующий скрипт той же стадии видел результат.
5. Рабочая транзакция завершается через `ROLLBACK`, соединение закрывается. Shadow-стратегии открывают собственные SQL-сеансы. Пакетная очистка удаляет оставшиеся истёкшие строки с `FOR UPDATE SKIP LOCKED`.

### Роли PostgreSQL

| Роль | Реестр | Cutoff | Рабочая схема |
|---|---|---|---|
| `abflow_publisher` | Вставка в три таблицы. Чтение `strategy_id`, `version`, `checksum`, `editor_data` опубликованной версии | — | — |
| `abflow_registry` | Чтение трёх таблиц | Чтение полей поиска и порога, чтение глобальной строки | Удаление истёкших строк. Чтение ключей и `created_at`. Привилегия `UPDATE(created_at)` нужна для блокирующего чтения, RLS с `WITH CHECK (false)` запрещает обновление строк. |
| `abflow_runtime` | — | — | Чтение представлений, чтение и вставка рабочих строк под `request_scope`. Обновление только `status`, `order_position`, `reject_reason` у офферов. |

Политика `request_cleanup` открывает `abflow_registry` строки старше одной секунды. Порог удаления задаёт сервис, по умолчанию 180 секунд. Пакетная очистка выполняется каждые 30 секунд, стандартный размер пакета — 1000 офферов и 1000 контекстов. Миграция 018 отзывает общий доступ к `pg_catalog.set_config` в этой БД.

[Роли](../roles.sql) · [Права на реестр](../migrations/014_strategy_registry_access.sql) · [Права на Cutoff](../migrations/015_cutoff_access.sql) · [Права на рабочую схему](../migrations/016_request_access.sql) · [Политика очистки](../migrations/017_request_cleanup_access.sql)

### Индексы вне первичных и уникальных ключей

| Таблица | Индекс | Назначение |
|---|---|---|
| `partner_settings.cutoff_npv_settings` | `(product_type, point_id) WHERE point_id IS NOT NULL` | Поиск правил для продукта и точки |
| `strategy_runtime.strategy_context` | `(created_at)` | Пакетное удаление старых контекстов |
| `strategy_runtime.strategy_offer` | `(created_at)` | Пакетное удаление старых офферов |

[Индекс Cutoff](../migrations/008_cutoff_point_index.sql) · [Индексы очистки](../migrations/011_request_cleanup_indexes.sql)

## Исходники схем

Диаграммы можно перегенерировать из DOT с помощью Graphviz из корня репозитория.

```bash
dot -Tsvg db/architecture/schema.dot -o db/architecture/schema.svg
dot -Tsvg db/architecture/request-flow.dot -o db/architecture/request-flow.svg
```
