import type { FileKey } from '../model';
import type { JobUpdate } from './jobs';

export type SqlCheckKey = Exclude<FileKey, 'FIXTURES'> | 'filters';
export type SqlCheck = { key: SqlCheckKey; source: string; column: string; booleanColumn?: boolean };
export type SqlValidationResponse =
  | { type: 'progress'; update: JobUpdate }
  | { type: 'complete' }
  | { type: 'error'; message: string };

export function validateSql(scripts: SqlCheck[], signal: AbortSignal, update: (event: JobUpdate) => void): Promise<void> {
  return new Promise((resolve, reject) => {
    signal.throwIfAborted();
    const worker = new Worker(new URL('./sqlValidation.worker.ts', import.meta.url), { type: 'module' });
    const abort = () => finish(() => reject(signal.reason));
    const timeout = window.setTimeout(() => finish(() => reject(new Error('Проверка SQL не уложилась во время.'))), 20_000);

    function finish(settle: () => void) {
      window.clearTimeout(timeout);
      signal.removeEventListener('abort', abort);
      worker.terminate();
      settle();
    }

    signal.addEventListener('abort', abort, { once: true });
    worker.onmessage = ({ data }: MessageEvent<SqlValidationResponse>) => {
      if (data.type === 'progress') update(data.update);
      else if (data.type === 'error') finish(() => reject(new Error(data.message)));
      else finish(resolve);
    };
    worker.onerror = (event) => {
      event.preventDefault();
      finish(() => reject(new Error('Не удалось запустить PostgreSQL в браузере.')));
    };
    worker.postMessage(scripts);
  });
}
