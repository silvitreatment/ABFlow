import { strToU8, zipSync } from 'fflate';
import { offerFilterSql } from './filters/offerFilters';
import { files, filtersFile, sqlFiles, versionNumber, type Strategy } from './model';

export function strategyPackage(strategy: Strategy) {
  const version = versionNumber(strategy);
  const filters = offerFilterSql(strategy.content.offerFilters ?? []);
  const manifest = {
    id: strategy.id,
    version,
    name: strategy.content.name.trim(),
    description: strategy.content.description.trim() || undefined,
    dco_keys: [],
    scripts: [
      ...sqlFiles.map(({ key, file }) => ({ script_type: key, script_file: file })),
      ...(filters ? [{ script_type: 'OFFER_PROCESSING', script_file: filtersFile.file, execution_order: 1 }] : []),
    ],
  };
  const sources: Record<string, string> = Object.fromEntries(
    files.map(({ key, file }) => [file, strategy.content.files[key]]),
  );
  if (filters) sources[filtersFile.file] = filters;
  return { manifest, sources };
}

export function downloadStrategy(strategy: Strategy): void {
  const { manifest, sources } = strategyPackage(strategy);
  const archive = zipSync({
    'strategy.json': strToU8(JSON.stringify(manifest, null, 2) + '\n'),
    ...Object.fromEntries(Object.entries(sources).map(([file, source]) => [file, strToU8(source)])),
  });
  const url = URL.createObjectURL(new Blob([new Uint8Array(archive)], { type: 'application/zip' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `${manifest.id}-v${manifest.version}.zip`;
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1_000);
}
