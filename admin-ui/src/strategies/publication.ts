import { strategyPackage } from './export';
import type { Strategy } from './model';

export async function publishStrategy(strategy: Strategy, token: string): Promise<number> {
  const { manifest, sources } = strategyPackage(strategy);
  const response = await fetch('/admin/strategies/versions', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({
      bundle: {
        ...manifest,
        scripts: manifest.scripts.map((script) => ({
          execution_order: 0,
          ...script,
          script_sql: sources[script.script_file],
          enabled: true,
        })),
      },
      fixtures: strategy.content.files.FIXTURES,
      offerFilters: strategy.content.offerFilters ?? [],
    }),
  });
  const result = await response.json().catch(() => undefined);
  if (!response.ok || !Number.isInteger(result?.version)) {
    throw new Error(result?.message ?? 'Не удалось сохранить стратегию в БД.');
  }
  return result.version;
}
