import type { OfferFilter } from './filters/offerFilters';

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

export const validId = (id: string) => id !== 'fallback' && /^[A-Za-z0-9._-]{1,100}$/.test(id);
export const changed = (strategy: Strategy) =>
  JSON.stringify(strategy.content) !== JSON.stringify(strategy.versions[0]?.content);
export const versionNumber = (strategy: Strategy) =>
  (strategy.versions[0]?.number ?? 0) + Number(changed(strategy));
