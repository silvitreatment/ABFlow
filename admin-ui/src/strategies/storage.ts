import { examples } from './examples';
import type { Strategy } from './model';

const storageKey = 'abflow.admin.strategies.v1';

export function readStrategies(): Strategy[] {
  try {
    const stored = JSON.parse(localStorage.getItem(storageKey) ?? 'null') as Strategy[] | null;
    if (Array.isArray(stored) && stored.length && stored.every((entry) => entry?.content?.files && Array.isArray(entry.versions))) {
      return stored;
    }
  } catch {
    // Load the built-in examples if storage is unavailable or incompatible.
  }
  return examples;
}

export function writeStrategies(strategies: Strategy[]): void {
  localStorage.setItem(storageKey, JSON.stringify(strategies));
}
