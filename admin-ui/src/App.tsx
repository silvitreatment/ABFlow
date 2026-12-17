import { useEffect, useRef, useState } from 'react';
import { Inspector, type InspectorTab } from './Inspector';
import { OfferFilterForm } from './OfferFilterForm';
import { SqlEditor } from './SqlEditor';
import { StrategyDialog } from './StrategyDialog';
import {
  changed, downloadStrategy, examples, modes, newStrategy, validate, versionNumber,
  type CheckResult, type Content, type FileKey, type Strategy, type Version,
} from './strategies';

const storageKey = 'abflow.admin.strategies.v1';

function readStrategies(): Strategy[] {
  try {
    const stored = JSON.parse(localStorage.getItem(storageKey) ?? 'null') as Strategy[] | null;
    if (Array.isArray(stored) && stored.length && stored.every((entry) => entry?.content?.files && Array.isArray(entry.versions))) {
      return stored;
    }
  } catch {
    // Load the built-in examples if storage is unavailable or incompatible.
  }
  return examples;
}

export default function App() {
  const [strategies, setStrategies] = useState(readStrategies);
  const [selectedId, setSelectedId] = useState(() => strategies[0].id);
  const [activeFile, setActiveFile] = useState<FileKey>('OFFER_PROCESSING');
  const [editorRevision, setEditorRevision] = useState(0);
  const [inspector, setInspector] = useState<InspectorTab>('checks');
  const [query, setQuery] = useState('');
  const [draftsOnly, setDraftsOnly] = useState(false);
  const [listOpen, setListOpen] = useState(false);
  const [dialog, setDialog] = useState<'new' | 'edit'>();
  const [results, setResults] = useState<CheckResult[]>();
  const [message, setMessage] = useState('');
  const [storageFailed, setStorageFailed] = useState(false);
  const search = useRef<HTMLInputElement>(null);

  const strategy = strategies.find(({ id }) => id === selectedId) ?? strategies[0];
  const isDirty = changed(strategy);
  const version = versionNumber(strategy);
  const term = query.trim().toLocaleLowerCase('ru');
  const shown = strategies.filter((entry) =>
    (!draftsOnly || entry.mode === 'draft' || changed(entry))
    && (entry.id.toLowerCase().includes(term) || entry.content.name.toLocaleLowerCase('ru').includes(term)));

  useEffect(() => {
    try {
      localStorage.setItem(storageKey, JSON.stringify(strategies));
      setStorageFailed(false);
    } catch {
      setStorageFailed(true);
    }
  }, [strategies]);

  useEffect(() => {
    if (!message) return;
    const timeout = window.setTimeout(() => setMessage(''), 3500);
    return () => window.clearTimeout(timeout);
  }, [message]);

  useEffect(() => {
    const shortcut = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setListOpen(true);
        window.requestAnimationFrame(() => search.current?.focus());
      }
    };
    window.addEventListener('keydown', shortcut);
    return () => window.removeEventListener('keydown', shortcut);
  }, []);

  function select(entry: Strategy) {
    setSelectedId(entry.id);
    setActiveFile(entry.versions.length ? 'OFFER_PROCESSING' : 'IS_APPLICABLE');
    setResults(undefined);
    setListOpen(false);
  }

  function edit(update: (content: Content) => Content) {
    setResults(undefined);
    setStrategies((previous) => previous.map((entry) =>
      entry.id === strategy.id ? { ...entry, content: update(entry.content) } : entry));
  }

  function saveVersion() {
    if (!isDirty) return;
    const snapshot: Version = { number: version, savedAt: new Date().toISOString(), content: strategy.content };
    setStrategies((previous) => previous.map((entry) =>
      entry.id === strategy.id ? { ...entry, versions: [snapshot, ...entry.versions] } : entry));
    setMessage(`Версия ${version} сохранена локально`);
  }

  function openChecks() {
    setInspector('checks');
    if (window.matchMedia('(max-width: 760px)').matches) {
      document.getElementById('strategy-inspector')?.scrollIntoView({ block: 'start' });
    }
  }

  function check() {
    const result = validate(strategy);
    setResults(result);
    openChecks();
    return result.every(({ ok }) => ok);
  }

  function exportForCi() {
    if (!check()) {
      setMessage('Исправьте ошибки перед экспортом');
      return;
    }
    try {
      downloadStrategy(strategy);
      saveVersion();
      setMessage(`Архив ${strategy.id}-v${version}.zip подготовлен`);
    } catch {
      setMessage('Не удалось подготовить ZIP-архив');
    }
  }

  function restore(snapshot: Version) {
    if (isDirty && !window.confirm('Заменить текущий черновик содержимым сохранённой версии?')) return;
    edit(() => snapshot.content);
    setEditorRevision((revision) => revision + 1);
    setMessage(`Версия ${snapshot.number} открыта в редакторе`);
  }

  function saveProperties(id: string, name: string, description: string) {
    if (dialog === 'edit') edit((content) => ({ ...content, name, description }));
    else {
      const entry = newStrategy(id, name, description);
      setStrategies((previous) => [entry, ...previous]);
      setQuery('');
      select(entry);
    }
    setDialog(undefined);
  }

  return (
    <div className="app">
      <a className="skip-link" href="#strategy-editor">Перейти к редактору</a>
      <header className="topbar">
        <strong>ABFlow</strong>
        <button type="button" className="list-toggle" aria-expanded={listOpen} aria-controls="strategy-list"
          onClick={() => setListOpen((open) => !open)}>Стратегии</button>
        {storageFailed && <span role="alert">Хранилище браузера недоступно</span>}
      </header>
      <div className="workspace">
        <aside id="strategy-list" className={listOpen ? 'strategy-list list-open' : 'strategy-list'} aria-label="Стратегии">
          <div className="list-heading">
            <h2>Стратегии</h2>
            <button type="button" onClick={() => setDialog('new')}>Создать</button>
          </div>
          <input ref={search} className="search" type="search" placeholder="Название или ID"
            aria-label="Поиск стратегий" value={query} onChange={(event) => setQuery(event.target.value)} />
          <label className="filter">
            <input type="checkbox" checked={draftsOnly} onChange={(event) => setDraftsOnly(event.target.checked)} />
            Только черновики
          </label>
          <ul className="strategy-entries">
            {shown.map((entry) => (
              <li key={entry.id}>
                <button type="button" className="strategy-entry" aria-pressed={entry.id === strategy.id}
                  onClick={() => select(entry)}>
                  <strong>{entry.content.name}</strong>
                  <span><code>{entry.id}</code> · {modes[changed(entry) ? 'draft' : entry.mode]}</span>
                </button>
              </li>
            ))}
          </ul>
          {shown.length === 0 && (
            <div className="empty-list">
              <p>Стратегии не найдены.</p>
              <button type="button" onClick={() => { setQuery(''); setDraftsOnly(false); }}>Сбросить фильтры</button>
            </div>
          )}
        </aside>
        <main className="main" id="strategy-editor" tabIndex={-1}>
          <div className="title-line">
            <h1>{strategy.content.name}</h1>
            <span className="version">v{version}{isDirty ? ' · Черновик' : ''}</span>
          </div>
          <div className="toolbar">
            <button type="button" className="primary" onClick={saveVersion} disabled={!isDirty}>Сохранить</button>
            <button type="button" onClick={check}>Проверить</button>
            <button type="button" onClick={exportForCi}>Экспорт для CI</button>
            <button type="button" onClick={() => setDialog('edit')}>Свойства</button>
          </div>
          <OfferFilterForm key={strategy.id} filters={strategy.content.offerFilters ?? []}
            onChange={(offerFilters) => edit(({ offerFilters: _, ...content }) =>
              offerFilters.length ? { ...content, offerFilters } : content)} />
          <SqlEditor key={`${strategy.id}:${editorRevision}`} strategyId={strategy.id} activeFile={activeFile} value={strategy.content.files[activeFile]}
            onChange={(value) => edit((content) => ({ ...content, files: { ...content.files, [activeFile]: value } }))}
            onSelect={setActiveFile} notify={setMessage} />
        </main>
        <Inspector strategy={strategy} active={inspector} results={results} onSelect={setInspector} onRestore={restore} />
      </div>
      {dialog && <StrategyDialog strategy={dialog === 'edit' ? strategy : undefined}
        ids={new Set(strategies.map(({ id }) => id))} onClose={() => setDialog(undefined)} onSave={saveProperties} />}
      {message && <div className="notice" role="status">{message}
        <button type="button" aria-label="Скрыть уведомление" onClick={() => setMessage('')}>×</button>
      </div>}
    </div>
  );
}
