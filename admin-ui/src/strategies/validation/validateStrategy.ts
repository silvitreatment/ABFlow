import { strToU8 } from 'fflate';
import { offerFilterSql } from '../filters/offerFilters';
import { files, validId, type Strategy } from '../model';
import type { JobKey, JobUpdate } from './jobs';
import { validateSql, type SqlCheck, type SqlCheckKey } from './sqlValidation';

const outputColumns = {
  IS_APPLICABLE: 'applicable',
  PRODUCT_SELECTION: 'product_type',
  OFFER_PROCESSING: 'offer_id',
  filters: 'offer_id',
} satisfies Record<SqlCheckKey, string>;

const endpoints = ['product_selection', 'offer_processing'] as const;

function asRecord(value: unknown): Record<string, unknown> | undefined {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
    ? value as Record<string, unknown> : undefined;
}

function checkFixtures(source: string, id: string): string | undefined {
  let fixtures: unknown;
  try {
    fixtures = JSON.parse(source);
  } catch (error) {
    return error instanceof SyntaxError ? `Ошибка JSON. ${error.message}` : 'Исправьте синтаксис JSON.';
  }
  if (!Array.isArray(fixtures) || fixtures.length === 0) return 'Добавьте сценарии для обеих ручек.';
  const covered = new Set<string>();
  for (const [index, fixture] of fixtures.entries()) {
    const item = asRecord(fixture);
    if (!item || (item.endpoint !== 'product_selection' && item.endpoint !== 'offer_processing')
      || !asRecord(item.request) || !('response' in item)) {
      return `Сценарий ${index + 1}. Укажите endpoint, объект request и ожидаемый response.`;
    }
    const status = item.status === undefined ? 200 : item.status;
    if (typeof status !== 'number' || !Number.isInteger(status) || status < 100 || status > 599) {
      return `Сценарий ${index + 1}. Укажите целочисленный HTTP-статус от 100 до 599.`;
    }
    if (status === 200 && asRecord(asRecord(item.response)?.strategy)?.strategyId === id) {
      covered.add(item.endpoint);
    }
  }
  const missing = endpoints.filter((endpoint) => !covered.has(endpoint));
  if (missing.length) return `Добавьте успешный сценарий для ${missing.join(', ')} с ID стратегии ${id}.`;
}

export async function validate(strategy: Strategy, signal: AbortSignal, update: (event: JobUpdate) => void) {
  function localCheck(key: JobKey, success: string, check: () => string | undefined) {
    update({ key, status: 'running' });
    const issue = check();
    update(issue ? { key, status: 'failed', message: issue } : { key, status: 'passed', message: success });
  }

  localCheck('metadata', 'ID и название заполнены.', () => {
    const name = strategy.content.name.trim();
    if (!validId(strategy.id) || !name || name.length > 200) return 'Проверьте ID и название.';
  });
  localCheck('FIXTURES', 'Структура сценариев обеих ручек проверена.', () =>
    checkFixtures(strategy.content.files.FIXTURES, strategy.id));

  const scripts: SqlCheck[] = [];
  function addScript(key: SqlCheckKey, readSource: () => string) {
    try {
      const source = readSource();
      if (!source.trim() || strToU8(source).length > 256 * 1024) {
        throw new Error('SQL должен быть непустым и занимать до 256 КБ.');
      }
      scripts.push({ key, source, column: outputColumns[key], booleanColumn: key === 'IS_APPLICABLE' });
    } catch (error) {
      update({ key, status: 'failed', message: error instanceof Error ? error.message : 'Проверьте SQL.' });
    }
  }

  for (const { key } of files) {
    if (key !== 'FIXTURES') addScript(key, () => strategy.content.files[key]);
  }
  const filters = strategy.content.offerFilters;
  if (filters?.length) addScript('filters', () => offerFilterSql(filters));

  if (scripts.length) {
    update({ key: 'engine', status: 'running' });
    await validateSql(scripts, signal, update);
  } else {
    update({ key: 'engine', status: 'skipped', message: 'Нет SQL-файлов для проверки.' });
  }
}
