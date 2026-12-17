import type { Ref } from 'react';
import { changed, modes, type Strategy } from './model';

type ListFilters = { query: string; draftsOnly: boolean };

export function StrategyList({
  strategies, selectedId, filters, open, searchRef, onFilterChange, onSelect, onCreate,
}: {
  strategies: Strategy[];
  selectedId: string;
  filters: ListFilters;
  open: boolean;
  searchRef: Ref<HTMLInputElement>;
  onFilterChange: (filters: ListFilters) => void;
  onSelect: (strategy: Strategy) => void;
  onCreate: () => void;
}) {
  const term = filters.query.trim().toLocaleLowerCase('ru');
  const shown = strategies.filter((entry) =>
    (!filters.draftsOnly || entry.mode === 'draft' || changed(entry))
    && (entry.id.toLowerCase().includes(term) || entry.content.name.toLocaleLowerCase('ru').includes(term)));

  return (
    <aside id="strategy-list" className={open ? 'strategy-list list-open' : 'strategy-list'} aria-label="Стратегии">
      <div className="list-heading">
        <h2>Стратегии</h2>
        <button type="button" onClick={onCreate}>Создать</button>
      </div>
      <input ref={searchRef} className="search" type="search" placeholder="Название или ID"
        aria-label="Поиск стратегий" value={filters.query} onChange={(event) => onFilterChange({ ...filters, query: event.target.value })} />
      <label className="filter">
        <input type="checkbox" checked={filters.draftsOnly} onChange={(event) => onFilterChange({ ...filters, draftsOnly: event.target.checked })} />
        Только черновики
      </label>
      <ul className="strategy-entries">
        {shown.map((entry) => (
          <li key={entry.id}>
            <button type="button" className="strategy-entry" aria-pressed={entry.id === selectedId}
              onClick={() => onSelect(entry)}>
              <strong>{entry.content.name}</strong>
              <span><code>{entry.id}</code> · {modes[changed(entry) ? 'draft' : entry.mode]}</span>
            </button>
          </li>
        ))}
      </ul>
      {shown.length === 0 && (
        <div className="empty-list">
          <p>Стратегии не найдены.</p>
          <button type="button" onClick={() => onFilterChange({ query: '', draftsOnly: false })}>Сбросить фильтры</button>
        </div>
      )}
    </aside>
  );
}
