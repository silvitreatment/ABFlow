# HTTP API

[Swagger UI](http://127.0.0.1:5173/swagger/) и [openapi-spec.yaml](http://127.0.0.1:5173/openapi-spec.yaml) доступны через Nginx и Vite на порту редактора. При изменении порта используйте адрес из вывода скрипта запуска. Swagger UI отправляет запросы через тот же сервер. Для импорта в другие инструменты используйте [файл из репозитория](../openapi-spec.yaml) и укажите адрес стенда.

Чтобы проверить доступ, нажмите **Authorize**, вставьте ключ издателя без префикса `Bearer` и выполните `GET /admin/session`. Ожидаемый ответ — `publisher`. Публикация через **Try it out** записывает данные в подключённую БД. Пример создаёт версию `swagger-example` без активации.

Примеры используют локальный сервис на `http://127.0.0.1:8080`, активную версию `npv-cutoff` и глобальный порог NPV `0`. [Запуск и активация](operations.md) · [Жизненный цикл версии](strategies.md)

| Метод | Маршрут | Результат |
|---|---|---|
| POST | `/v2/product_selection` | Продукты, сведения о партнёре и ID стратегии |
| POST | `/v2/offer_processing` | Исходные группы офферов с решениями и ID стратегии |
| GET | `/health/ready` | Состояние снимка реестра |
| GET | `/admin/session` | Проверка доступа издателя |
| POST | `/admin/strategies/versions` | Номер сохранённой версии |
| GET | `/admin/demo/traffic` | Последние обмены синтетического трафика в профиле `dev` |

Для POST передавайте `Content-Type: application/json`. Оба маршрута `/v2` принимают необязательный `X-Request-Id` в стандартной форме UUID с дефисами. Если заголовок отсутствует, сервис создаёт UUID. Состояние между вызовами передаётся входным JSON. [Изоляция SQL-сеанса](architecture.md#изоляция-по-requestid)

## Общие поля

| Поле | Формат |
|---|---|
| `amount` | JSON-число. Обязательно при выборе продуктов |
| `interface` | Объект с полем `name`. Обязателен при выборе продуктов |
| `partner` | Необязательный JSON. Из объекта читаются `pointId`, `pointName`, `isBnplMultiOffer`, а также `channel` и `crmId` |
| `additionalFields` | Необязательный объект со строковыми значениями. Например, `{"allow_client_commission":"false"}` |

Допустимые `interface.name` — `Dolyame`, `DB`, `Shopping`, `TInstallment`. Для `DB`, `Shopping` и `TInstallment` указывается `interface.ssoId`. Каналы интерфейса передаются строками с учётом регистра. Примеры — `Dolyame/Online`, `Dolyame/Offline`, `Shopping/SHOPPING_POS`, `TInstallment/TCB_ONLINE`. Поля маршрутизации могут также прийти через `additionalFields`, если соответствующее значение не задано в интерфейсе или партнёре. ID точки берётся из `partner.pointId`, затем из `additionalFields.point_id`. Для обработки офферов используется верхнеуровневый `ssoId`. [Типы интерфейсов](../service/src/main/scala/abflow/decision/request/InterfaceType.scala) · [Приоритеты полей](../service/src/main/scala/abflow/http/v2/V2DecisionMapper.scala)

## Выбор продуктов

`productTypes` — необязательный массив из `BNPL`, `POS`, `RPK`, `BNPL_BROKER`, `POS_BROKER` и `CREDIT_CARD`. Если поле пропущено, сервис рассматривает все типы. В ответе каждая строка `products` содержит `productType`, а также заданные стратегией условия, например `tariffId`, `term`, `termType`, `minAmount`, `maxAmount` и `cutoff`. [Модель ответа](../service/src/main/scala/abflow/http/v2/ProductSelectionModels.scala)

```bash
curl -fsS http://127.0.0.1:8080/v2/product_selection \
  -H 'Content-Type: application/json' \
  -H 'X-Request-Id: 9381dc65-c819-4b68-a790-476c2a903bd2' \
  --data '{"amount":1000,"interface":{"name":"Dolyame","channel":"Online"},"productTypes":["BNPL","RPK"]}'
```

```json
{
  "products": [{"productType": "BNPL"}],
  "partner": {"pointId": "", "pointName": "", "isBnplMultiOffer": false},
  "strategy": {"strategyId": "npv-cutoff"}
}
```

## Обработка офферов

Передайте обязательные `strategyId` и `ssoId`. Доступные группы — `bnplOffers`, `posOffers`, `rpkOffers`, `brokerOffers`, `posBrokerOffers` и `creditCardOffers`. Каждая группа необязательна. В каждом оффере обязателен уникальный в пределах запроса `offerId`.

| Дополнительные поля оффера | Назначение |
|---|---|
| `npv`, `cutoffNpv`, `clientCommissionPercent`, `firstPaymentPercent` | Экономика оффера и входной порог |
| `maxTerm`, `maxTermType` | Срок и единица измерения `DAY`, `WEEK`, `MONTH` или `YEAR` |
| `offerPid`, `applicationId`, `finInstitute` | Идентификаторы и финансовая организация |
| `tariffSettings` | Объект с `baseRate`, `reverseCommission` и `partnerCommissionType` |

Порядок офферов в ответе совпадает с входом. Стратегия возвращает `status` (`AGR` или `REJ`), `order` и `rejectReason` там, где эти значения заданы. `rejectReason` разрешён только для `REJ`. При отсутствии решения у оффера нет поля `status`. [Модель оффера](../service/src/main/scala/abflow/http/v2/OfferProcessingModels.scala)

```bash
curl -fsS http://127.0.0.1:8080/v2/offer_processing \
  -H 'Content-Type: application/json' \
  --data '{
    "strategyId":"npv-cutoff",
    "ssoId":"docs-example",
    "bnplOffers":[
      {"offerId":"low","npv":-1},
      {"offerId":"high","npv":20},
      {"offerId":"unevaluated","maxTerm":4}
    ],
    "posOffers":[]
  }'
```

```json
{
  "bnplOffers": [
    {"offerId": "low", "status": "REJ", "order": 2, "rejectReason": "NPV_CUTOFF", "npv": -1},
    {"offerId": "high", "status": "AGR", "order": 1, "npv": 20},
    {"offerId": "unevaluated", "maxTerm": 4}
  ],
  "posOffers": [],
  "strategy": {"strategyId": "npv-cutoff"}
}
```

## Статусы и фолбэк

| Ситуация | Результат |
|---|---|
| Неверный UUID, пустой ID стратегии или оффера, повтор ID оффера, превышение лимита | HTTP 400 с `code = "BAD_REQUEST"` и пояснением в `message` |
| Тело запроса не соответствует HTTP-модели | Ошибка декодирования HTTP-контракта |
| Стратегия недоступна или выполнение завершилось фолбэком | HTTP 200 с `strategy.strategyId = "fallback"`. Возвращаются запрошенные продукты или офферы без решений |
| Снимок реестра свежий | `GET /health/ready` возвращает HTTP 200 и текст `ready` |
| Свежий снимок отсутствует | `GET /health/ready` возвращает HTTP 503 и `code = "REGISTRY_UNAVAILABLE"` |

[Маршруты и ошибки](../service/src/main/scala/abflow/http/v2/DecisionEndpoints.scala) · [Поведение при сбоях](architecture.md)

## Административные маршруты

**GET `/admin/session`** проверяет заголовок `Authorization: Bearer <ключ публикации>`. Возвращает HTTP 200 и текст `publisher` с `Cache-Control: no-store`, 401 при отсутствующем или неверном ключе, 503 при отключённой публикации. Это общий ключ роли издателя. Сервер проверяет его при каждом сохранении. Ключ хранится в памяти экрана проверок до выхода, закрытия экрана или обновления страницы. Для отзыва ключа на всех устройствах смените `ABFLOW_PUBLICATION_TOKEN` и пересоздайте контейнер API. Маршруты принятия решений и готовности открыты.

**POST `/admin/strategies/versions`** принимает `Authorization: Bearer <ключ публикации>`. Тело содержит `bundle`, строку `fixtures` с JSON и массив `offerFilters`. В `bundle` передаются `id`, `version`, `name`, необязательное `description`, пустой `dco_keys` и `scripts`. Каждый скрипт включает `script_type`, `script_file`, `script_sql`, `execution_order` и `enabled`. Успешный ответ имеет вид `{"version":4}`. HTTP 400 означает неверный пакет, 401 — неверный ключ, 409 — конфликт номера версии, 503 — отключённый маршрут публикации или ошибку БД. Маршрут записывает версию. Её активация выполняется отдельно. [Контракт пакета](../service/src/main/scala/abflow/strategy/registry/StrategyPublication.scala) · [Активация версии](strategies.md#активация-переключение-режима-и-откат)

**GET `/admin/demo/traffic`** в профиле `dev` возвращает до 50 последних обменов из `demo.strategy_traffic`. Запись содержит `requestId`, общий для пары вызовов `flowId`, `scenario`, `endpoint`, фактический `strategyId` при наличии, время, статус и JSON запроса и ответа. Интерфейс опрашивает маршрут каждые пять секунд. [Запуск генератора](../demo/README.md)
