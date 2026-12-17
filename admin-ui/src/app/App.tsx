import { useEffect, useRef, useState } from 'react';
import { SqlEditor } from '../strategies/editor/SqlEditor';
import { downloadStrategy } from '../strategies/export';
import { OfferFilterForm } from '../strategies/filters/OfferFilterForm';
import { changed, newStrategy, versionNumber, type Content, type FileKey, type Strategy, type Version } from '../strategies/model';
import { readStrategies, writeStrategies } from '../strategies/storage';
import { StrategyDialog } from '../strategies/StrategyDialog';
import { StrategyInspector, type InspectorTab } from '../strategies/StrategyInspector';
import { StrategyList } from '../strategies/StrategyList';
import { validate, type CheckResult } from '../strategies/validation';

export default function App() {
  const [strategies, setStrategies] = useState(readStrategies);
  const [selectedId, setSelectedId] = useState(() => strategies[0].id);
  const [activeFile, setActiveFile] = useState<FileKey>('OFFER_PROCESSING');
  const [editorRevision, setEditorRevision] = useState(0);
  const [inspector, setInspector] = useState<InspectorTab>('checks');
  const [listFilters, setListFilters] = useState({ query: '', draftsOnly: false });
  const [listOpen, setListOpen] = useState(false);
  const [dialog, setDialog] = useState<'new' | 'edit'>();
  const [results, setResults] = useState<CheckResult[]>();
  const [message, setMessage] = useState('');
  const [storageFailed, setStorageFailed] = useState(false);
  const search = useRef<HTMLInputElement>(null);

  const strategy = strategies.find(({ id }) => id === selectedId) ?? strategies[0];
  const isDirty = changed(strategy);
  const version = versionNumber(strategy);

  useEffect(() => {
    try {
      writeStrategies(strategies);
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
      setListFilters((filters) => ({ ...filters, query: '' }));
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
        <StrategyList strategies={strategies} selectedId={strategy.id} filters={listFilters} open={listOpen}
          searchRef={search} onFilterChange={setListFilters} onSelect={select} onCreate={() => setDialog('new')} />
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
        <StrategyInspector strategy={strategy} active={inspector} results={results} onSelect={setInspector} onRestore={restore} />
      </div>
      {dialog && <StrategyDialog strategy={dialog === 'edit' ? strategy : undefined}
        ids={new Set(strategies.map(({ id }) => id))} onClose={() => setDialog(undefined)} onSave={saveProperties} />}
      {message && <div className="notice" role="status">{message}
        <button type="button" aria-label="Скрыть уведомление" onClick={() => setMessage('')}>×</button>
      </div>}
    </div>
  );
}
