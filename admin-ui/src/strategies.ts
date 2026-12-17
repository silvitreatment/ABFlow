import { strToU8, zipSync } from 'fflate';
import { offerFilterSql, type OfferFilter } from './offerFilters';
import npvManifest from '../../strategy-ci/example/strategy.json';
import npvApplicable from '../../strategy-ci/example/is_applicable.sql?raw';
import npvSelection from '../../strategy-ci/example/product_selection.sql?raw';
import npvProcessing from '../../strategy-ci/example/offer_processing.sql?raw';
import npvFixtures from '../../strategy-ci/example/fixtures.json?raw';

export const files = [
  { key: 'IS_APPLICABLE', file: 'is_applicable.sql' },
  { key: 'PRODUCT_SELECTION', file: 'product_selection.sql' },
  { key: 'OFFER_PROCESSING', file: 'offer_processing.sql' },
  { key: 'FIXTURES', file: 'fixtures.json' },
] as const;

export type FileKey = (typeof files)[number]['key'];
export type Content = {
  name: string;
  description: string;
  files: Record<FileKey, string>;
  offerFilters?: OfferFilter[];
};
export type Version = { number: number; savedAt: string; content: Content };
export type Mode = 'enabled' | 'shadow' | 'disabled' | 'draft';
export type Strategy = { id: string; mode: Mode; content: Content; versions: Version[] };

export const modes: Record<Mode, string> = {
  enabled: 'Активна',
  shadow: 'Shadow',
  disabled: 'Отключена',
  draft: 'Черновик',
};

const templates: Content['files'] = {
  IS_APPLICABLE: 'SELECT TRUE AS applicable;\n',
  PRODUCT_SELECTION: 'SELECT unnest(product_types) AS product_type\nFROM context;\n',
  OFFER_PROCESSING: 'SELECT offer_id, NULL::text AS status\nFROM offers;\n',
  FIXTURES: '[]\n',
};

export function newStrategy(id: string, name: string, description = ''): Strategy {
  return { id, mode: 'draft', content: { name, description, files: { ...templates } }, versions: [] };
}

function example(id: string, name: string, mode: Mode, version: number, description: string): Strategy {
  const strategy = newStrategy(id, name, description);
  return {
    ...strategy, mode,
    versions: version ? [{ number: version, savedAt: '2026-12-05T13:30:00Z', content: strategy.content }] : [],
  };
}

const npv = example(npvManifest.id, npvManifest.name, 'enabled', npvManifest.version, npvManifest.description);
const npvContent: Content = {
  ...npv.content,
  files: {
    IS_APPLICABLE: npvApplicable,
    PRODUCT_SELECTION: npvSelection,
    OFFER_PROCESSING: npvProcessing,
    FIXTURES: npvFixtures,
  },
};

export const examples: Strategy[] = [
  { ...npv, content: npvContent, versions: [{ ...npv.versions[0], content: npvContent }] },
  example('shopping-pos', 'Shopping POS', 'shadow', 1, 'Обработка POS-офферов для Shopping.'),
  example('bnpl-installments', 'Рассрочка BNPL', 'draft', 0, 'Черновик стратегии отбора офферов BNPL.'),
  example('pos-default', 'Базовая POS-стратегия', 'disabled', 1, 'Резервная стратегия для POS.'),
];

export const validId = (id: string) => id !== 'fallback' && /^[A-Za-z0-9._-]{1,100}$/.test(id);
export const changed = (strategy: Strategy) =>
  JSON.stringify(strategy.content) !== JSON.stringify(strategy.versions[0]?.content);
export const versionNumber = (strategy: Strategy) =>
  (strategy.versions[0]?.number ?? 0) + Number(changed(strategy));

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

export function downloadStrategy(strategy: Strategy): void {
  const version = versionNumber(strategy);
  const scripts = files.filter(({ key }) => key !== 'FIXTURES');
  const filters = offerFilterSql(strategy.content.offerFilters ?? []);
  const filtersFile = 'offer_filters.sql';
  const manifest = {
    id: strategy.id,
    version,
    name: strategy.content.name.trim(),
    description: strategy.content.description.trim() || undefined,
    dco_keys: [],
    scripts: [
      ...scripts.map(({ key, file }) => ({ script_type: key, script_file: file })),
      ...(filters ? [{ script_type: 'OFFER_PROCESSING', script_file: filtersFile, execution_order: 1 }] : []),
    ],
  };
  const archive = zipSync({
    'strategy.json': strToU8(JSON.stringify(manifest, null, 2) + '\n'),
    ...Object.fromEntries(files.map(({ key, file }) => [file, strToU8(strategy.content.files[key])])),
    ...(filters ? { [filtersFile]: strToU8(filters) } : {}),
  });
  const url = URL.createObjectURL(new Blob([new Uint8Array(archive)], { type: 'application/zip' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `${strategy.id}-v${version}.zip`;
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1_000);
}
