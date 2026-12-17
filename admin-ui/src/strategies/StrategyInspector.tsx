import type { Strategy, Version } from './model';
import type { CheckResult } from './validation';

export type InspectorTab = 'checks' | 'schema' | 'history';

const checks = [
  { key: 'metadata', title: 'Манифест' },
  { key: 'sql', title: 'SQL-файлы' },
  { key: 'fixtures', title: 'Сценарии API' },
  { key: 'filters', title: 'Фильтры офферов' },
] as const;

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
  results: CheckResult[] | undefined;
  onSelect: (tab: InspectorTab) => void;
  onRestore: (version: Version) => void;
}) {
  return (
    <aside className="inspector" id="strategy-inspector" aria-label="Информация о стратегии">
      <nav className="tabs" aria-label="Панель стратегии">
        <button type="button" aria-pressed={props.active === 'checks'} onClick={() => props.onSelect('checks')}>Проверки</button>
        <button type="button" aria-pressed={props.active === 'schema'} onClick={() => props.onSelect('schema')}>Схема</button>
        <button type="button" aria-pressed={props.active === 'history'} onClick={() => props.onSelect('history')}>Версии</button>
      </nav>
      <div className="inspector-content">
        {props.active === 'checks' && (
          <>
            <div aria-live="polite">
              {props.results ? (
                <ul className="check-list">
                  {props.results.map((result) => {
                    const check = checks.find(({ key }) => key === result.key);
                    return (
                      <li key={result.key}>
                        <strong>{check?.title}</strong>
                        <p>{result.ok ? 'Пройдено' : result.message}</p>
                      </li>
                    );
                  })}
                </ul>
              ) : <p>Проверка ещё не запускалась.</p>}
            </div>
            <p className="ci-note">SQL и HTTP проверяются в CI.</p>
          </>
        )}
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
