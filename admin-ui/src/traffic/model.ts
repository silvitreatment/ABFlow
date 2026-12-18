export type Json = null | boolean | number | string | Json[] | { [key: string]: Json };

export type Exchange = {
  observedAt: string;
  requestId: string;
  flowId: string;
  scenario: string;
  endpoint: 'product_selection' | 'offer_processing';
  strategyId?: string;
  httpStatus?: number;
  elapsedMs: number;
  request: Json;
  response: Json;
};

export const scenarioNames: Record<string, string> = {
  'npv-online': 'NPV и Cutoff',
  'npv-no-commission': 'Запрет комиссии',
  'ab-control': 'A/B · Control',
  'ab-test': 'A/B · Test',
  'shopping-fallback': 'Shopping · Резервный сценарий',
};

export const endpointNames = {
  product_selection: 'Выбор продуктов',
  offer_processing: 'Обработка офферов',
};

export function object(value: Json | undefined): Record<string, Json> {
  return value && typeof value === 'object' && !Array.isArray(value) ? value : {};
}

export function objects(value: Json | undefined) {
  return Array.isArray(value) ? value.map(object) : [];
}
