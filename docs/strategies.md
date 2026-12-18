# Разработка и публикация стратегий

## Формат версии

Версия стратегии состоит из манифеста `strategy.json` и файлов SQL. `fixtures.json` хранит входные запросы и ожидаемые HTTP-ответы для проверок. ID может содержать от 1 до 100 латинских букв, цифр, точек, дефисов и подчёркиваний. Значение `fallback` зарезервировано. Номер версии — положительный `int32`.

Минимальный манифест для CLI.

```json
{
  "id": "npv-cutoff",
  "version": 3,
  "name": "Фильтрация по NPV",
  "dco_keys": [],
  "scripts": [
    {"script_type": "IS_APPLICABLE", "script_file": "is_applicable.sql"},
    {"script_type": "PRODUCT_SELECTION", "script_file": "product_selection.sql"},
    {"script_type": "OFFER_PROCESSING", "script_file": "offer_processing.sql"}
  ]
}
```

CLI поддерживает несколько скриптов одной стадии. `execution_order` по умолчанию равен `0`, `enabled` — `true`. В версиях из редактора необязательный `offer_filters.sql` публикуется как `OFFER_PROCESSING` с `execution_order = 1`. Порядок чтения скриптов версии определяется `execution_order`, временем создания и ID строки. [Сборка пакета](../strategy-ci/strategy_ci/bundle.py) · [Чтение реестра](../service/src/main/scala/abflow/strategy/registry/postgres/StrategyRepositoryImpl.scala)

## Контракт SQL

| Стадия | Что читает | Что возвращает |
|---|---|---|
| `IS_APPLICABLE` | Представление `context` | Ровно одну строку со столбцом `applicable BOOLEAN` |
| `PRODUCT_SELECTION` | `context`, в том числе `product_types` | `product_type` и необязательные `tariff_id`, `term`, `term_type`, `min_amount`, `max_amount`, `cutoff`, `min_client_commission`, `max_client_commission`, `min_loan_interest_rate`, `max_loan_interest_rate` |
| `OFFER_PROCESSING` | `offers` и при необходимости `context` | `offer_id` и необязательные `status`, `order_position`, `reject_reason` |

Каждый файл содержит один SQL-запрос, который можно выполнить через курсор. Скрипты могут читать представления по коротким именам `context` и `offers`. Имена выходных столбцов указываются в `snake_case`. Для выбора действует лимит `ABFLOW_MAX_PRODUCT_ROWS` на скрипт. Для обработки число строк не должно превышать число входных офферов. Пустой результат оставляет офферы без новых решений. Дубли `offer_id`, неизвестные ID и несовместимая пара `status` и `reject_reason` приводят к ошибке исполнения. Для `reject_reason` требуется `REJ`. [Декодирование результата](../service/src/main/scala/abflow/strategy/execution/postgres/StrategyResultRows.scala) · [Ограничения обработки](../service/src/main/scala/abflow/decision/processing/OfferProcessing.scala)

Пример минимальных SQL-запросов.

```sql
-- is_applicable.sql
SELECT EXISTS (SELECT 1 FROM context WHERE amount > 0) AS applicable;
```

```sql
-- product_selection.sql
SELECT unnest(product_types) AS product_type
FROM context;
```

```sql
-- offer_processing.sql
SELECT offer_id, 'REJ'::text AS status, 'NPV_CUTOFF'::text AS reject_reason
FROM offers
WHERE npv < cutoff_npv;
```

## Фильтры и A/B

Фильтры редактора формируют дополнительный SQL-скрипт после основной обработки. Нарушение условия отклоняет оффер. Если нарушены несколько условий, используется причина первого из них. При отсутствующем значении сравнение пропускается. Уже отклонённые офферы сохраняют своё решение. Диапазон задаётся двумя условиями, например `срок >= 3` и `срок <= 12` с единицей «Месяцы». [Реализация фильтров](../admin-ui/src/strategies/filters/offerFilters.ts)

Демонстрационная стратегия A/B читает `context.dco_results` для ключа `octopus/random_reject_new`. В группе Test она отклоняет все подходящие BNPL-офферы. Control сначала проверяет наличие BNPL с `npv > cutoff_npv` и отдельно ищет оффер без комиссии. При нескольких офферах без комиссии выбирается первый по `offer_id` в сортировке `C`. При отсутствии назначения DCO выполняется Control. Условия входа в эксперимент проверяются и в SQL обработки, поскольку API позволяет вызвать эту стадию напрямую. [Скрипты и тестовые сценарии A/B](../strategy-ci/random-rejection/)

CLI сохраняет поле `dco` из манифеста в метаданных скрипта. В рантайме ветка исполнения определяется условиями в SQL, которые читают `dco_results`. [Публикация CLI](../strategy-ci/strategy_ci/postgres.py) · [Загрузка активных скриптов](../service/src/main/scala/abflow/strategy/registry/postgres/StrategyRepositoryImpl.scala)

## Проверки и публикация

1. В редакторе откройте **«Проверки»**. Воркеры PGlite поднимают рабочую схему в браузере и проверяют SQL через курсор от имени `abflow_runtime`. Проверяются имена обязательных столбцов и тип `applicable`. В `fixtures.json` требуется успешный сценарий с ID этой стратегии для каждого маршрута.
2. После успешных проверок введите ключ публикации и нажмите **«Сохранить в БД»** либо выгрузите ZIP кнопкой **«Экспорт для CI»**. Черновики и история редактора доступны в текущем браузере. Версия из редактора сохраняет SQL, исходные фильтры и сценарии в реестре.
3. Для проверки фактического поведения активируйте версию на тестовом стенде и запустите `strategy.py verify`. Утилита сравнивает HTTP-статус и весь JSON. Браузерная проверка проверяет структуру сценариев и SQL на рабочей схеме, а `verify` отправляет запросы на реальный сервис.

Новый ID регистрируется в режиме `disabled`. Публикация пишет версию и её скрипты в одной транзакции. Через CLI повтор той же версии с той же контрольной суммой проходит успешно. Изменённое содержимое требует нового номера. При сохранении из UI сервер может назначить номер выше запрошенного. Повтор сохранения того же пакета и данных редактора возвращает сохранённую версию. [Пошаговые команды CLI](../strategy-ci/README.md) · [Настройка сохранения из редактора](operations.md)

## Активация, переключение режима и откат

Под ролью администратора БД сначала проверьте доступные номера версий и текущий режим. Пример для локального `npv-cutoff`.

```sql
SELECT s.id, s.mode, s.active_version, v.version, v.created_at
FROM registry.sql_strategies AS s
JOIN registry.sql_strategy_versions AS v ON v.strategy_id = s.id
WHERE s.id = 'npv-cutoff'
ORDER BY v.version DESC;
```

Выберите опубликованную версию. Для влияния на клиентский ответ используется `enabled`, для фонового сравнения — `shadow`.

```sql
UPDATE registry.sql_strategies
SET active_version = 3, mode = 'enabled'
WHERE id = 'npv-cutoff';
```

Для отката задайте номер предыдущей опубликованной версии. Чтобы снять стратегию с обработки, установите `mode = 'disabled'`. После изменения дождитесь загрузки нового снимка и повторите запрос. Доступность `/health/ready` означает, что снимок свежий, поэтому для подтверждения переключения проверяйте фактический результат стратегии. [Порядок обновления снимка](architecture.md#реестр-dco-и-фоновая-работа)
