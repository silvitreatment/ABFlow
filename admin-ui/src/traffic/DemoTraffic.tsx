import { useEffect, useRef, useState } from 'react';
import { ExchangeDetails } from './ExchangeDetails';
import { scenarioNames, type Exchange } from './model';
import './traffic.css';

const date = new Intl.DateTimeFormat('ru', { dateStyle: 'short', timeStyle: 'medium' });

export function DemoTraffic({ onBack }: { onBack: () => void }) {
  const [exchanges, setExchanges] = useState<Exchange[]>();
  const [selected, setSelected] = useState<string>();
  const [strategy, setStrategy] = useState('');
  const [live, setLive] = useState(true);
  const [revision, setRevision] = useState(0);
  const [error, setError] = useState('');
  const heading = useRef<HTMLHeadingElement>(null);

  useEffect(() => { heading.current?.focus(); }, []);

  useEffect(() => {
    if (!live) return;
    const timer = window.setInterval(() => setRevision((value) => value + 1), 5000);
    return () => window.clearInterval(timer);
  }, [live]);

  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      try {
        const response = await fetch('/admin/demo/traffic', { signal: controller.signal, cache: 'no-store' });
        if (response.status === 404) throw new Error('Демо-трафик доступен в профиле dev.');
        if (!response.ok) throw new Error('Журнал демо-трафика недоступен.');
        const data = await response.json() as Exchange[];
        if (controller.signal.aborted) return;
        setExchanges(data);
        setError('');
        setSelected((previous) => previous ?? data[0]?.flowId);
      } catch (cause) {
        if (!controller.signal.aborted) {
          setError(cause instanceof Error ? cause.message : 'Не удалось обновить журнал.');
        }
      }
    }
    void load();
    return () => controller.abort();
  }, [revision]);

  const flows = new Map<string, Exchange[]>();
  const strategies = new Set<string>();
  for (const exchange of exchanges ?? []) {
    const flow = flows.get(exchange.flowId);
    if (flow) flow.push(exchange);
    else flows.set(exchange.flowId, [exchange]);
    if (exchange.strategyId) strategies.add(exchange.strategyId);
  }
  if (strategy) strategies.add(strategy);
  const visible = [...flows.values()].filter((flow) => !strategy || flow.some((row) => row.strategyId === strategy));
  const active = visible.find((flow) => flow[0].flowId === selected) ?? visible[0];
  const current = active?.[0];

  return (
    <main className="traffic" id="demo-traffic" tabIndex={-1}>
      <button type="button" onClick={onBack}>К редактору</button>
      <h1 ref={heading} tabIndex={-1}>Демо-трафик</h1>
      <div className="toolbar">
        <label>Стратегия <select value={strategy} onChange={(event) => setStrategy(event.target.value)}>
          <option value="">Все</option>
          {[...strategies].sort().map((id) => <option key={id} value={id}>{id}</option>)}
        </select></label>
        <button type="button" onClick={() => setRevision((value) => value + 1)}>Обновить</button>
        <button type="button" onClick={() => setLive((value) => !value)}>{live ? 'Приостановить обновление' : 'Возобновить обновление'}</button>
      </div>
      {error && <p role="alert">{error}</p>}
      {!exchanges && !error && <p role="status">Загрузка трафика…</p>}
      {exchanges && !current && <p>Заявок пока нет.</p>}
      {active && current && (
        <div className="traffic-layout">
          <section className="traffic-flows" aria-labelledby="traffic-flows-title">
            <h2 id="traffic-flows-title">Последние заявки</h2>
            <ul>{visible.map(([latest]) => (
              <li key={latest.flowId}>
                <button type="button" aria-pressed={latest.flowId === current.flowId} onClick={() => setSelected(latest.flowId)}>
                  <strong>{scenarioNames[latest.scenario] ?? latest.scenario}</strong>
                  <span>{date.format(new Date(latest.observedAt))} · {latest.strategyId ?? '—'}</span>
                </button>
              </li>
            ))}</ul>
          </section>
          <section className="traffic-flow">
            <h2>{scenarioNames[current.scenario] ?? current.scenario}</h2>
            <p className="traffic-flow-id"><code>{current.flowId}</code></p>
            {[...active].reverse().map((exchange) => <ExchangeDetails key={exchange.requestId} exchange={exchange} />)}
          </section>
        </div>
      )}
    </main>
  );
}
