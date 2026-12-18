import { useEffect, useRef, useState } from 'react';
import type { Strategy } from '../model';
import { createJobs, type Job } from './jobs';
import { validate } from './validateStrategy';

export function useValidationRun() {
  const [jobs, setJobs] = useState<Job[]>([]);
  const run = useRef<AbortController | null>(null);

  useEffect(() => () => run.current?.abort(), []);

  function reset() {
    run.current?.abort();
    run.current = null;
    setJobs([]);
  }

  function cancel() {
    run.current?.abort();
    run.current = null;
    setJobs((current) => current.map((job) => job.status === 'pending' || job.status === 'running'
      ? { ...job, status: 'canceled', message: 'Запуск остановлен.' } : job));
  }

  async function start(strategy: Strategy) {
    run.current?.abort();
    const controller = new AbortController();
    run.current = controller;
    setJobs(createJobs(strategy));
    try {
      await validate(strategy, controller.signal, (update) => {
        if (!controller.signal.aborted) {
          setJobs((current) => current.map((job) => job.key === update.key ? { ...job, ...update } : job));
        }
      });
    } catch (error) {
      if (!controller.signal.aborted) {
        const message = error instanceof Error ? error.message : 'Не удалось проверить стратегию.';
        setJobs((current) => {
          const failed = current.find((job) => job.status === 'running') ?? current.find((job) => job.status === 'pending');
          return current.map((job) => {
            if (job.key === failed?.key) return { ...job, status: 'failed', message };
            if (job.status === 'pending') return { ...job, status: 'skipped', message: 'Запуск завершился с ошибкой.' };
            return job;
          });
        });
      }
    } finally {
      if (run.current === controller) run.current = null;
    }
  }

  return {
    jobs,
    start,
    cancel,
    reset,
    running: jobs.some((job) => job.status === 'pending' || job.status === 'running'),
    passed: jobs.length > 0 && jobs.every((job) => job.status === 'passed'),
  };
}
