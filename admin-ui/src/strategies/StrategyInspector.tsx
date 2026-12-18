import type { Strategy, Version } from './model';

export type InspectorTab = 'schema' | 'history';

const schema = [
  { name: 'context', fields: [
    ['id', 'UUID'], ['amount', 'NUMERIC'], ['interface_type', 'TEXT'],
    ['product_types', 'TEXT[]'], ['allow_client_commission', 'BOOLEAN'], ['additional_fields', 'JSONB'],
  ] },
  { name: 'offers', fields: [
    ['id', 'UUID'], ['offer_id', 'TEXT'], ['product_type', 'TEXT'], ['npv', 'NUMERIC'],
    ['cutoff_npv', 'NUMERIC'], ['client_commission_percent', 'NUMERIC'], ['status', 'TEXT'],
  ] },
] as const;

const date = new Intl.DateTimeFormat('ru', { dateStyle: 'medium', timeStyle: 'short' });

export function StrategyInspector(props: {
  strategy: Strategy;
  active: InspectorTab;
  onSelect: (tab: InspectorTab) => void;
  onRestore: (version: Version) => void;
}) {
  return (
    <aside className="inspector" id="strategy-inspector" aria-label="Информация о стратегии">
      <nav className="tabs" aria-label="Панель стратегии">
        <button type="button" aria-pressed={props.active === 'schema'} onClick={() => props.onSelect('schema')}>Схема</button>
        <button type="button" aria-pressed={props.active === 'history'} onClick={() => props.onSelect('history')}>Версии</button>
      </nav>
      <div className="inspector-content">
        {props.active === 'schema' && schema.map(({ name, fields }) => (
          <details key={name} className="schema-item" open>
            <summary><code>{name}</code></summary>
            <dl>{fields.map(([name, type]) => <div key={name}><dt>{name}</dt><dd>{type}</dd></div>)}</dl>
          </details>
        ))}
        {props.active === 'history' && (
          props.strategy.versions.length === 0 ? <p>Сохранённых версий нет.</p> : (
            <ul className="version-list">
              {props.strategy.versions.map((version) => (
                <li key={version.number}>
                  <strong>v{version.number}</strong>
                  {version.published && <span>В БД</span>}
                  <time dateTime={version.savedAt}>{date.format(new Date(version.savedAt))}</time>
                  <button type="button" aria-label={`Восстановить версию ${version.number}`}
                    onClick={() => props.onRestore(version)}>Восстановить</button>
                </li>
              ))}
            </ul>
          )
        )}
      </div>
    </aside>
  );
}
