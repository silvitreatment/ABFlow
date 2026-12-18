import { files, type FileKey, type Strategy } from '../model';

export type JobKey = FileKey | 'metadata' | 'engine' | 'filters';
export type JobStatus = 'pending' | 'running' | 'passed' | 'failed' | 'skipped' | 'canceled';
export type Job = { key: JobKey; title: string; file?: FileKey; status: JobStatus; message?: string };
export type JobUpdate =
  | { key: JobKey; status: 'running' }
  | { key: JobKey; status: 'passed' | 'failed' | 'skipped'; message: string };

export function createJobs(strategy: Strategy): Job[] {
  function pending(key: JobKey, title: string, file?: FileKey): Job {
    return { key, title, file, status: 'pending' };
  }
  return [
    pending('metadata', 'Манифест'),
    pending('FIXTURES', 'fixtures.json', 'FIXTURES'),
    pending('engine', 'Подготовка PostgreSQL'),
    ...files.filter(({ key }) => key !== 'FIXTURES').map(({ key, file }) => pending(key, file, key)),
    ...(strategy.content.offerFilters?.length ? [pending('filters', 'offer_filters.sql')] : []),
  ];
}
