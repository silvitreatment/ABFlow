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
  onBack: () => void;
  onRun: () => void;
  onCancel: () => void;
  onExport: () => void;
  onOpenFile: (file: FileKey) => void;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  const [selected, setSelected] = useState<JobKey>();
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
      <button type="button" onClick={props.onBack}>К редактору</button>
      <div className="run-heading">
        <h1 ref={heading} tabIndex={-1}>Проверки стратегии</h1>
        <p>{props.strategyName} · v{props.version}</p>
      </div>
      <div className="run-toolbar">
        <span role="status">{summary}</span>
        <div className="run-actions">
          {props.running
            ? <button type="button" onClick={props.onCancel}>Отменить</button>
            : <button type="button" onClick={() => { setSelected(undefined); props.onRun(); }}>Запустить снова</button>}
          <button type="button" className="primary" onClick={props.onExport} disabled={!props.passed}>Экспорт для CI</button>
        </div>
      </div>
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
              {file && <button type="button" onClick={() => props.onOpenFile(file)}>Открыть файл</button>}
            </div>
            <pre className="job-log">{job.message ?? statusText[job.status]}</pre>
          </section>
        )}
      </div>
    </main>
  );
}
