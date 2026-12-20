import { useEffect, useRef, useState } from 'react';
import type { FileKey } from '../model';
import type { Job, JobKey, JobStatus } from './jobs';
import './validationRun.css';

const statusText: Record<JobStatus, string> = {
  pending: 'В очереди',
  running: 'Выполняется',
  passed: 'Успешно',
  failed: 'Ошибка',
  skipped: 'Пропущена',
  canceled: 'Отменена',
};

export function ValidationRun(props: {
  strategyName: string;
  version: number;
  jobs: Job[];
  running: boolean;
  passed: boolean;
  saving: boolean;
  published: boolean;
  publicationError: string;
  onBack: () => void;
  onRun: () => void;
  onCancel: () => void;
  onExport: () => void;
  onPublish: (token: string) => Promise<void>;
  onOpenFile: (file: FileKey) => void;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  const [selected, setSelected] = useState<JobKey>();
  const [key, setKey] = useState('');
  const [token, setToken] = useState('');
  const [checking, setChecking] = useState(false);
  const [loginError, setLoginError] = useState('');

  async function login() {
    const value = key.trim();
    if (!value || checking) return;
    setChecking(true);
    setLoginError('');
    try {
      const response = await fetch('/admin/session', {
        headers: { Authorization: `Bearer ${value}` },
        cache: 'no-store',
      });
      if (response.status === 401) return setLoginError('Проверьте ключ публикации.');
      if (!response.ok || await response.text() !== 'publisher') {
        return setLoginError('Публикация недоступна. Проверьте настройки сервиса.');
      }
      setToken(value);
      setKey('');
    } catch {
      setLoginError('Не удалось подключиться к сервису.');
    } finally {
      setChecking(false);
    }
  }

  const job = props.jobs.find(({ key }) => key === selected)
    ?? props.jobs.find(({ status }) => status === 'failed')
    ?? props.jobs.find(({ status }) => status === 'running')
    ?? props.jobs.find(({ status }) => status === 'canceled')
    ?? props.jobs[0];
  const file = job?.file;
  const finished = props.jobs.filter(({ status }) => status !== 'pending' && status !== 'running').length;
  const failed = props.jobs.filter(({ status }) => status === 'failed').length;
  const canceled = props.jobs.some(({ status }) => status === 'canceled');
  const summary = props.running ? `Выполнено ${finished} из ${props.jobs.length}`
    : failed ? `Ошибок: ${failed}`
      : canceled ? 'Запуск отменён'
        : props.passed ? 'Все проверки пройдены'
          : 'Проверки ещё не запускались';

  useEffect(() => { heading.current?.focus(); }, []);

  return (
    <main className="validation-run" id="validation-run" tabIndex={-1}>
      <button type="button" onClick={props.onBack} disabled={props.saving}>К редактору</button>
      <div className="run-heading">
        <h1 ref={heading} tabIndex={-1}>Проверки стратегии</h1>
        <p>{props.strategyName} · v{props.version}</p>
      </div>
      <div className="run-toolbar">
        <span role="status">{summary}</span>
        <div className="run-actions">
          {props.running
            ? <button type="button" onClick={props.onCancel}>Отменить</button>
            : <button type="button" onClick={() => { setSelected(undefined); props.onRun(); }} disabled={props.saving}>Запустить снова</button>}
          <button type="button" onClick={props.onExport} disabled={!props.passed || props.saving}>Экспорт для CI</button>
          {token ? (
            <button type="button" disabled={props.saving} onClick={() => setToken('')}>Издатель · Выйти</button>
          ) : props.passed && !props.published && (
            <form className="run-actions" onSubmit={(event) => { event.preventDefault(); void login(); }}>
              <input type="password" aria-label="Ключ публикации" placeholder="Ключ публикации"
                autoComplete="off" value={key} required disabled={checking}
                onChange={(event) => setKey(event.target.value)} />
              <button type="submit" disabled={checking || !key.trim()}>{checking ? 'Вход…' : 'Войти'}</button>
            </form>
          )}
          <button type="button" className="primary"
            disabled={!props.passed || props.saving || props.published || !token.trim()}
            onClick={() => void props.onPublish(token.trim())}>
            {props.saving ? 'Сохранение…' : props.published ? 'Сохранено в БД' : 'Сохранить в БД'}
          </button>
        </div>
      </div>
      {loginError && <p role="alert">{loginError}</p>}
      {props.publicationError && <p role="alert">{props.publicationError}</p>}
      <div className="run-layout">
        <section className="run-jobs" aria-labelledby="jobs-heading">
          <h2 id="jobs-heading">Задачи</h2>
          <ul>
            {props.jobs.map((entry) => (
              <li key={entry.key}>
                <button type="button" aria-pressed={job?.key === entry.key} onClick={() => setSelected(entry.key)}>
                  <span>{entry.title}</span>
                  <span className={`job-status job-status-${entry.status}`}>{statusText[entry.status]}</span>
                </button>
              </li>
            ))}
          </ul>
        </section>
        {job && (
          <section className="run-output" aria-labelledby="output-heading">
            <div className="job-heading">
              <h2 id="output-heading">{job.title}</h2>
              {file && <button type="button" onClick={() => props.onOpenFile(file)} disabled={props.saving}>Открыть файл</button>}
            </div>
            <pre className="job-log">{job.message ?? statusText[job.status]}</pre>
          </section>
        )}
      </div>
    </main>
  );
}
