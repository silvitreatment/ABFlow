import { strToU8, zipSync } from 'fflate';
import { offerFilterSql } from './filters/offerFilters';
import { files, versionNumber, type Strategy } from './model';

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
