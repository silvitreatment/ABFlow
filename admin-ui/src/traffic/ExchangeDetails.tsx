import { endpointNames, object, objects, type Exchange, type Json } from './model';

const offerGroups = {
  bnplOffers: 'BNPL', posOffers: 'POS', rpkOffers: 'RPK',
  brokerOffers: 'BNPL Broker', posBrokerOffers: 'POS Broker', creditCardOffers: 'Credit Card',
};

function display(value: Json | undefined) {
  return typeof value === 'string' || typeof value === 'number' ? value : '—';
}

function ProductResults({ request, response }: Pick<Exchange, 'request' | 'response'>) {
  const requested = object(request).productTypes;
  const selected = object(response).products;
  if (!Array.isArray(selected)) return null;
  const products = objects(selected).map((product) => product.productType).filter((value) => typeof value === 'string');
  return (
    <dl className="traffic-metadata">
      <div><dt>Запрошены</dt><dd>{Array.isArray(requested) ? requested.join(', ') : 'Все продукты'}</dd></div>
      <div><dt>Выбраны</dt><dd>{products.join(', ') || 'Нет продуктов'}</dd></div>
    </dl>
  );
}

function OfferResults({ request, response }: Pick<Exchange, 'request' | 'response'>) {
  const incoming = object(request);
  const outgoing = object(response);
  const offers = Object.entries(offerGroups).flatMap(([key, product]) => {
    const inputs = new Map(objects(incoming[key]).map((offer) => [offer.offerId, offer]));
    return objects(outgoing[key]).map((offer) => ({ product, offer, input: inputs.get(offer.offerId) }));
  });
  if (offers.length === 0) return null;
  return (
    <div className="traffic-table">
      <table aria-label="Решения по офферам">
        <thead><tr>
          <th>Оффер</th><th>Продукт</th><th>NPV</th><th>Комиссия, %</th><th>Решение</th><th>Причина</th><th>Позиция</th>
        </tr></thead>
        <tbody>{offers.map(({ product, offer, input }) => (
          <tr key={`${product}:${offer.offerId}`}>
            <td>{display(offer.offerId)}</td><td>{product}</td>
            <td>{display(input?.npv)}</td><td>{display(input?.clientCommissionPercent)}</td>
            <td>{offer.status === 'AGR' ? 'Одобрен' : offer.status === 'REJ' ? 'Отклонён' : 'Без оценки'}</td>
            <td>{display(offer.rejectReason)}</td><td>{display(offer.order)}</td>
          </tr>
        ))}</tbody>
      </table>
    </div>
  );
}

export function ExchangeDetails({ exchange }: { exchange: Exchange }) {
  const { endpoint, httpStatus, elapsedMs, requestId, response, request, strategyId } = exchange;
  const error = object(response).message ?? object(response).error;
  return (
    <section className="traffic-exchange">
      <h3>{endpointNames[endpoint]}</h3>
      <dl className="traffic-metadata">
        <div><dt>Стратегия</dt><dd>{strategyId ?? '—'}</dd></div>
        <div><dt>Ответ</dt><dd>{httpStatus ? `HTTP ${httpStatus}` : 'Нет ответа'} · {elapsedMs} мс</dd></div>
        <div><dt>Request ID</dt><dd><code>{requestId}</code></dd></div>
      </dl>
      {httpStatus === 200 && (endpoint === 'product_selection'
        ? <ProductResults request={request} response={response} />
        : <OfferResults request={request} response={response} />)}
      {typeof error === 'string' && <p>{error}</p>}
      <details>
        <summary>JSON запроса и ответа</summary>
        <div className="traffic-json">
          <section><h4>Запрос</h4><pre>{JSON.stringify(request, null, 2)}</pre></section>
          <section><h4>Ответ</h4><pre>{JSON.stringify(response, null, 2)}</pre></section>
        </div>
      </details>
    </section>
  );
}
