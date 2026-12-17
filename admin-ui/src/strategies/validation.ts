import { strToU8 } from 'fflate';
import { offerFilterSql } from './filters/offerFilters';
import { files, validId, type Strategy } from './model';

export type CheckResult = { key: 'metadata' | 'sql' | 'fixtures' | 'filters'; ok: boolean; message: string };

function asRecord(value: unknown): Record<string, unknown> | undefined {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
    ? value as Record<string, unknown> : undefined;
}

function checkFixtures(source: string, id: string): string | undefined {
  let fixtures: unknown;
  try {
    fixtures = JSON.parse(source);
  } catch {
    return 'Исправьте синтаксис JSON.';
  }
  if (!Array.isArray(fixtures) || fixtures.length === 0) return 'Добавьте сценарии для обеих ручек.';
  const covered = new Set<string>();
  for (const fixture of fixtures) {
    const item = asRecord(fixture);
    if (!item || (item.endpoint !== 'product_selection' && item.endpoint !== 'offer_processing')
      || !asRecord(item.request) || !('response' in item)) {
      return 'Укажите endpoint, request и response для каждого сценария.';
    }
    if ((item.status ?? 200) === 200 && asRecord(asRecord(item.response)?.strategy)?.strategyId === id) {
      covered.add(item.endpoint);
    }
  }
  if (covered.size < 2) return 'Нужен успешный сценарий с ID стратегии на каждой ручке.';
}

export function validate(strategy: Strategy): CheckResult[] {
  const name = strategy.content.name.trim();
  const metadataOk = validId(strategy.id) && name.length > 0 && name.length <= 200;
  const missing = files.filter(({ key }) => key !== 'FIXTURES'
    && (!strategy.content.files[key].trim() || strToU8(strategy.content.files[key]).length > 256 * 1024));
  const fixturesError = checkFixtures(strategy.content.files.FIXTURES, strategy.id);
  const results: CheckResult[] = [
    { key: 'metadata', ok: metadataOk, message: metadataOk ? 'ID и название заполнены.' : 'Проверьте ID и название.' },
    { key: 'sql', ok: missing.length === 0,
      message: missing.length ? 'Проверьте содержимое и размер SQL-файлов.' : 'Три файла заполнены, каждый до 256 КБ.' },
    { key: 'fixtures', ok: !fixturesError, message: fixturesError ?? 'В JSON представлены обе ручки.' },
  ];
  if (strategy.content.offerFilters?.length) {
    try {
      const filterSql = offerFilterSql(strategy.content.offerFilters);
      const ok = strToU8(filterSql).length <= 256 * 1024;
      results.push({ key: 'filters', ok, message: ok ? 'Условия заполнены.' : 'Сократите количество условий.' });
    } catch (error) {
      results.push({ key: 'filters', ok: false, message: error instanceof Error ? error.message : 'Проверьте условия.' });
    }
  }
  return results;
}
