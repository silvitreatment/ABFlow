import { useEffect, useRef, useState } from 'react';
import { SqlEditor } from '../strategies/editor/SqlEditor';
import { downloadStrategy } from '../strategies/export';
import { OfferFilterForm } from '../strategies/filters/OfferFilterForm';
import { changed, newStrategy, versionNumber, type Content, type FileKey, type Strategy, type Version } from '../strategies/model';
import { publishStrategy } from '../strategies/publication';
import { readStrategies, writeStrategies } from '../strategies/storage';
import { StrategyDialog } from '../strategies/StrategyDialog';
import { StrategyInspector, type InspectorTab } from '../strategies/StrategyInspector';
import { StrategyList } from '../strategies/StrategyList';
import { useValidationRun } from '../strategies/validation/useValidationRun';
import { ValidationRun } from '../strategies/validation/ValidationRun';
import { DemoTraffic } from '../traffic/DemoTraffic';

export default function App() {
  const [strategies, setStrategies] = useState(readStrategies);
  const [selectedId, setSelectedId] = useState(() => strategies[0].id);
  const [activeFile, setActiveFile] = useState<FileKey>('OFFER_PROCESSING');
  const [editorRevision, setEditorRevision] = useState(0);
  const [inspector, setInspector] = useState<InspectorTab>('schema');
  const [listFilters, setListFilters] = useState({ query: '', draftsOnly: false });
  const [listOpen, setListOpen] = useState(false);
  const [dialog, setDialog] = useState<'new' | 'edit'>();
  const [showValidation, setShowValidation] = useState(false);
  const [showTraffic, setShowTraffic] = useState(false);
  const [saving, setSaving] = useState(false);
  const [publicationError, setPublicationError] = useState('');
  const validation = useValidationRun();
  const [message, setMessage] = useState('');
  const [storageFailed, setStorageFailed] = useState(false);
  const search = useRef<HTMLInputElement>(null);

  const strategy = strategies.find(({ id }) => id === selectedId) ?? strategies[0];
  const isDirty = changed(strategy);
  const version = versionNumber(strategy);
  const published = !isDirty && strategy.versions[0]?.published === true;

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
      if (!showValidation && !showTraffic && (event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setListOpen(true);
        window.requestAnimationFrame(() => search.current?.focus());
      }
    };
    window.addEventListener('keydown', shortcut);
    return () => window.removeEventListener('keydown', shortcut);
  }, [showValidation, showTraffic]);

  function select(entry: Strategy) {
    setSelectedId(entry.id);
    setActiveFile(entry.versions.length ? 'OFFER_PROCESSING' : 'IS_APPLICABLE');
    validation.reset();
    setListOpen(false);
  }

  function edit(update: (content: Content) => Content) {
    validation.reset();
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
    setMessage('');
    setPublicationError('');
    setShowValidation(true);
    if (!validation.jobs.length) void validation.start(strategy);
  }

  function backToEditor(file?: FileKey) {
    if (file) setActiveFile(file);
    setShowValidation(false);
    window.requestAnimationFrame(() => {
      document.getElementById(file ? 'strategy-editor' : 'open-validation')?.focus();
    });
  }

  function exportForCi() {
    if (!validation.passed) return;
    try {
      downloadStrategy(strategy);
      saveVersion();
      setMessage(`Архив ${strategy.id}-v${version}.zip подготовлен`);
    } catch {
      setMessage('Не удалось подготовить ZIP-архив');
    }
  }

  async function publish(token: string) {
    if (!validation.passed || published || saving) return;
    setSaving(true);
    setPublicationError('');
    try {
      const number = await publishStrategy(strategy, token);
      const snapshot: Version = {
        number, savedAt: new Date().toISOString(), content: strategy.content, published: true,
      };
      setStrategies((previous) => previous.map((entry) => entry.id === strategy.id
        ? { ...entry, versions: [snapshot, ...entry.versions.filter((item) => item.number !== number)] }
        : entry));
      setMessage(`Версия ${number} сохранена в БД`);
    } catch (error) {
      setPublicationError(error instanceof Error ? error.message : 'Не удалось сохранить стратегию в БД.');
    } finally {
      setSaving(false);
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
      <a className="skip-link" href={showTraffic ? '#demo-traffic' : showValidation ? '#validation-run' : '#strategy-editor'}>
        {showTraffic ? 'Перейти к трафику' : showValidation ? 'Перейти к проверкам' : 'Перейти к редактору'}
      </a>
      <div hidden={showValidation || showTraffic}>
        <header className={storageFailed ? 'topbar with-alert' : 'topbar'}>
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
              <button type="button" onClick={saveVersion} disabled={!isDirty || validation.running}>Сохранить локально</button>
              <button type="button" id="open-validation" onClick={openChecks}>Проверки</button>
              <button type="button" onClick={() => setDialog('edit')}>Свойства</button>
              <button type="button" id="open-traffic" onClick={() => setShowTraffic(true)}>Демо-трафик</button>
            </div>
            <OfferFilterForm key={strategy.id} filters={strategy.content.offerFilters ?? []}
              onChange={(offerFilters) => edit(({ offerFilters: _, ...content }) =>
                offerFilters.length ? { ...content, offerFilters } : content)} />
            <SqlEditor key={`${strategy.id}:${editorRevision}`} strategyId={strategy.id} activeFile={activeFile} value={strategy.content.files[activeFile]}
              onChange={(value) => edit((content) => ({ ...content, files: { ...content.files, [activeFile]: value } }))}
              onSelect={setActiveFile} notify={setMessage} />
          </main>
          <StrategyInspector strategy={strategy} active={inspector} onSelect={setInspector} onRestore={restore} />
        </div>
      </div>
      {showValidation && (
        <ValidationRun strategyName={strategy.content.name} version={version} jobs={validation.jobs}
          running={validation.running} passed={validation.passed} onBack={() => backToEditor()}
          onRun={() => { setMessage(''); setPublicationError(''); void validation.start(strategy); }} onCancel={validation.cancel}
          saving={saving} published={published} publicationError={publicationError} onPublish={publish}
          onExport={exportForCi} onOpenFile={backToEditor} />
      )}
      {showTraffic && <DemoTraffic onBack={() => {
        setShowTraffic(false);
        window.requestAnimationFrame(() => document.getElementById('open-traffic')?.focus());
      }} />}
      {dialog && <StrategyDialog strategy={dialog === 'edit' ? strategy : undefined}
        ids={new Set(strategies.map(({ id }) => id))} onClose={() => setDialog(undefined)} onSave={saveProperties} />}
      {message && <div className="notice" role="status">{message}
        <button type="button" aria-label="Скрыть уведомление" onClick={() => setMessage('')}>×</button>
      </div>}
    </div>
  );
}
