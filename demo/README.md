# Демо-трафик для локальной БД

Генератор отправляет две связанные операции на каждую заявку. Сначала он запрашивает выбор продуктов, затем передаёт выбранный `strategyId` и набор офферов на обработку.

В редакторе откройте **«Демо-трафик»** и выберите заявку. Экран обновляется каждые пять секунд. Для каждого этапа видны результат, выбранная стратегия и полный JSON. Экран получает данные из демонстрационной таблицы в профиле `dev`.

Те же записи доступны в DBeaver.

```sql
SELECT observed_at, flow_id, scenario, endpoint, strategy_id,
       http_status, elapsed_ms, request, response
FROM demo.strategy_traffic
ORDER BY observed_at DESC
LIMIT 30;
```

У двух операций одной заявки общий `flow_id`. Поле `request_id` совпадает с HTTP-заголовком `X-Request-Id`.

## Повторный запуск на локальном стенде

Установите `psycopg` в Python-окружение. Соберите и опубликуйте примеры, затем запустите SQL-скрипт от имени администратора локальной БД.

```bash
python -m pip install 'psycopg[binary]>=3.2,<4'
export ABFLOW_PUBLISH_DSN=postgresql://abflow_publisher:local-publisher@127.0.0.1:5432/abflow
bundle_dir=$(mktemp -d)
for example in example random-rejection; do
  python strategy-ci/strategy.py bundle "strategy-ci/$example/strategy.json" "$bundle_dir/$example.json"
  python strategy-ci/strategy.py publish "$bundle_dir/$example.json"
done
docker compose exec -T postgres psql -U abflow_admin -d abflow -v ON_ERROR_STOP=1 --single-transaction < demo/seed.sql
```

Скрипт добавляет пороги для двух демонстрационных точек и активирует демо-стратегии при первом запуске. Для сценариев A/B задайте сервису `ABFLOW_DCO_MOCK_KEY=octopus/random_reject_new` и `ABFLOW_DCO_MOCK_TEST_PERCENT=50`.

```bash
export ABFLOW_DEMO_DSN=postgresql://abflow_admin:local-admin@127.0.0.1:5432/abflow
python demo/traffic.py
```

Генератор отправляет одну заявку каждые восемь секунд и пишет JSON в stdout. Нажмите Ctrl+C, чтобы остановить поток, или добавьте `--cycles 1`, чтобы отправить по одной заявке каждого из пяти сценариев.
